package com.logisticfleet.fleetassignmentservice.events;

import com.logisticfleet.events.FleetEvents;
import com.logisticfleet.fleetassignmentservice.assignment.AssignmentService;
import com.logisticfleet.fleetassignmentservice.catalog.FleetCatalogRepository;
import com.logisticfleet.fleetassignmentservice.driver.DriverStateRepository;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class OrderEventsListenerTests {

    private static final FleetEvents.Coordinates PICKUP =
            new FleetEvents.Coordinates(new BigDecimal("-41.2865"), new BigDecimal("174.7762"));
    private static final FleetEvents.Coordinates DELIVERY =
            new FleetEvents.Coordinates(new BigDecimal("-41.29"), new BigDecimal("174.78"));

    @Autowired private OrderCreatedHandler handler;
    @Autowired private OrderAssignmentRequestRepository requests;
    @Autowired private FleetCatalogRepository catalog;
    @Autowired private DriverStateRepository driverState;
    @Autowired private JdbcClient jdbc;
    @Autowired private JsonMapper json;
    @MockitoSpyBean private AssignmentService assignmentService;
    @MockitoSpyBean private FleetOutboxRepository outbox;

    private final UUID orderId = UUID.randomUUID();
    private final UUID eventId = UUID.randomUUID();
    private final UUID driverId = UUID.randomUUID();
    private final UUID cancellationEventId = UUID.randomUUID();
    private final UUID laterOrderId = UUID.randomUUID();

    @Test
    void assignsOnceWhenAnOrderCreatedEventIsDeliveredTwice() {
        createFreshDriver();
        var record = orderCreated(orderId.toString());
        var listener = new OrderEventsListener(json, handler, assignmentService);

        listener.receive(record);
        var deadline = deadline();
        listener.receive(record);
        assertEquals(deadline, deadline());
        assertTrue(jdbc.sql("""
                SELECT search_deadline_at = next_attempt_at AND
                    extract(epoch FROM search_deadline_at - received_at) BETWEEN 5 AND 15
                FROM order_assignment_requests WHERE order_id = ?
                """).param(orderId).query(Boolean.class).single());
        handler.retryPending(orderId);
        assertTrue(driverAvailable());
        assertNoOutboxEvent();
        makeRetryDue();
        handler.retryPending(orderId);
        listener.receive(record);

        verify(assignmentService).assignDriver(
                orderId, PICKUP.latitude().doubleValue(), PICKUP.longitude().doubleValue());

        assertEquals(eventId, jdbc.sql("""
                SELECT event_id FROM order_assignment_requests WHERE order_id = :orderId
                """).param("orderId", orderId).query(UUID.class).single());
        assertEquals(driverId, jdbc.sql("""
                SELECT a.driver_id
                FROM order_assignment_requests r
                JOIN assignments a ON a.id = r.assignment_id
                WHERE r.order_id = :orderId AND a.order_id = r.order_id AND a.status = 'ACTIVE'
                """).param("orderId", orderId).query(UUID.class).single());
        assertFalse(jdbc.sql("SELECT available FROM drivers WHERE id = :id")
                .param("id", driverId).query(Boolean.class).single());

        var assigned = jdbc.sql("""
                SELECT f.event_id, f.assignment_id, CAST(f.payload AS text) AS payload
                FROM fleet_outbox f
                JOIN order_assignment_requests r
                    ON r.assignment_id = f.assignment_id AND r.order_id = f.order_id
                WHERE f.order_id = :orderId AND f.topic = :topic AND f.published_at IS NULL
                """).param("orderId", orderId).param("topic", FleetEvents.FLEET_TOPIC)
                .query((rs, rowNum) -> {
                    var event = json.readValue(rs.getString("payload"), FleetEvents.DriverAssigned.class);
                    assertEquals(rs.getObject("event_id", UUID.class), event.eventId());
                    assertEquals(rs.getObject("assignment_id", UUID.class), event.assignmentId());
                    return event;
                }).single();
        assertEquals(FleetEvents.DRIVER_ASSIGNED, assigned.eventType());
        assertEquals(FleetEvents.V1, assigned.schemaVersion());
        assertEquals(orderId, assigned.orderId());
        assertEquals(driverId, assigned.driverId());
        assertEquals(PICKUP, assigned.pickup());
        assertEquals(DELIVERY, assigned.delivery());
        assertEquals(0, BigDecimal.ZERO.compareTo(assigned.straightLineDistanceMeters()));
    }

    @Test
    void keepsUnassignedRequestForLaterRecovery() {
        var listener = new OrderEventsListener(json, handler, assignmentService);

        listener.receive(orderCreated(orderId.toString()));

        assertTrue(jdbc.sql("""
                SELECT assignment_id IS NULL
                FROM order_assignment_requests
                WHERE order_id = :orderId AND event_id = :eventId
                  AND payload ->> 'eventType' = 'OrderCreated'
                """).param("orderId", orderId).param("eventId", eventId)
                .query(Boolean.class).single());
        assertNoOutboxEvent();
    }

    @Test
    void pendingOrderGetsOneAssignmentAndOneEventWhenADriverBecomesAvailable() {
        var listener = new OrderEventsListener(json, handler, assignmentService);
        listener.receive(orderCreated(orderId.toString()));
        assertFalse(requests.findDueOrders(100).contains(orderId));
        makeRetryDue();
        var firstDeadline = deadline();
        handler.retryPending(orderId);
        assertEquals(firstDeadline, deadline());
        assertFalse(requests.findDueOrders(100).contains(orderId));

        createFreshDriver();
        handler.retryPending(orderId);
        assertNoOutboxEvent();

        makeRetryDue();
        handler.retryPending(orderId);
        handler.retryPending(orderId);

        assertEquals(driverId, jdbc.sql("""
                SELECT a.driver_id
                FROM order_assignment_requests r
                JOIN assignments a ON a.id = r.assignment_id
                JOIN fleet_outbox f ON f.assignment_id = a.id AND f.order_id = r.order_id
                WHERE r.order_id = :id AND a.status = 'ACTIVE'
                  AND f.payload ->> 'eventType' = 'DriverAssigned'
                """).param("id", orderId).query(UUID.class).single());
    }

    @Test
    void cancelledOrderIsExcludedFromPendingRecovery() {
        var listener = new OrderEventsListener(json, handler, assignmentService);
        listener.receive(orderCreated(orderId.toString()));
        listener.receive(orderCancelled());
        makeRetryDue();
        createFreshDriver();

        assertTrue(requests.findDuePayload(orderId).isPresent());
        assertFalse(requests.findDueOrders(100).contains(orderId));
        handler.retryPending(orderId);

        assertNoOutboxEvent();
        assertTrue(driverAvailable());
    }

    @Test
    void keepsDueRequestWhenAssignmentProcessingFails() {
        doThrow(new IllegalStateException("Assignment unavailable"))
                .when(assignmentService).assignDriver(eq(orderId), anyDouble(), anyDouble());
        var listener = new OrderEventsListener(json, handler, assignmentService);

        listener.receive(orderCreated(orderId.toString()));
        makeRetryDue();
        assertThrows(IllegalStateException.class, () -> handler.retryPending(orderId));
        assertTrue(requests.findDuePayload(orderId).isPresent());
    }

    @Test
    void rollsBackDriverClaimAndOutboxWhenEventStagingFails() {
        createFreshDriver();
        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new IllegalStateException("Failure after the Fleet outbox insert");
        }).when(outbox).append(any(UUID.class), eq(orderId), any(UUID.class), anyString(), anyString());
        var listener = new OrderEventsListener(json, handler, assignmentService);

        listener.receive(orderCreated(orderId.toString()));
        makeRetryDue();
        var failure = assertThrows(IllegalStateException.class, () -> handler.retryPending(orderId));
        assertEquals("Failure after the Fleet outbox insert", failure.getMessage());

        assertTrue(requests.findDuePayload(orderId).isPresent());
        assertNoOutboxEvent();
        assertTrue(jdbc.sql("SELECT id FROM assignments WHERE order_id = :id")
                .param("id", orderId).query(UUID.class).optional().isEmpty());
        assertTrue(jdbc.sql("SELECT available FROM drivers WHERE id = :id")
                .param("id", driverId).query(Boolean.class).single());
    }

    @Test
    void rejectsMismatchedKafkaKeyBeforeSavingARequest() {
        var listener = new OrderEventsListener(json, handler, assignmentService);

        assertThrows(IllegalArgumentException.class, () -> listener.receive(orderCreated(UUID.randomUUID().toString())));

        assertNoRequest();
    }

    @Test
    void cancellationBeforeCreationPreventsBothKafkaAndDirectAssignment() {
        createFreshDriver();
        var listener = new OrderEventsListener(json, handler, assignmentService);

        listener.receive(orderCancelled());
        listener.receive(orderCreated(orderId.toString()));

        assertEquals(cancellationEventId, recordedCancellation());
        assertNoRequest();
        assertTrue(assignmentService.assignDriver(
                orderId, PICKUP.latitude().doubleValue(), PICKUP.longitude().doubleValue()).isEmpty());
        assertNoOutboxEvent();
        assertTrue(driverAvailable());
    }

    @Test
    void cancellationAfterClaimReleasesDriverAndReplayPreservesTheNextClaim() {
        createFreshDriver();
        var listener = new OrderEventsListener(json, handler, assignmentService);
        var cancellation = orderCancelled();

        listener.receive(orderCreated(orderId.toString()));
        makeRetryDue();
        handler.retryPending(orderId);
        assertFalse(driverAvailable());
        listener.receive(cancellation);

        assertEquals(cancellationEventId, recordedCancellation());
        assertTrue(jdbc.sql("""
                SELECT status = 'RELEASED' AND ended_at IS NOT NULL
                FROM assignments WHERE order_id = :id
                """).param("id", orderId).query(Boolean.class).single());
        assertTrue(driverAvailable());

        var laterAssignment = assignmentService.assignDriver(
                laterOrderId, PICKUP.latitude().doubleValue(), PICKUP.longitude().doubleValue())
                .orElseThrow();
        assertEquals(driverId, laterAssignment.driverId());
        listener.receive(cancellation);

        assertEquals(cancellationEventId, recordedCancellation());
        assertFalse(driverAvailable());
        assertEquals("ACTIVE", jdbc.sql("SELECT status FROM assignments WHERE id = :id")
                .param("id", laterAssignment.id()).query(String.class).single());
    }

    @AfterEach
    void removeTestData() {
        jdbc.sql("DELETE FROM fleet_outbox WHERE order_id = :id")
                .param("id", orderId).update();
        jdbc.sql("DELETE FROM order_assignment_requests WHERE order_id = :id")
                .param("id", orderId).update();
        jdbc.sql("DELETE FROM assignments WHERE order_id IN (:id, :laterId)")
                .param("id", orderId).param("laterId", laterOrderId).update();
        jdbc.sql("DELETE FROM cancelled_orders WHERE order_id = :id")
                .param("id", orderId).update();
        jdbc.sql("DELETE FROM driver_locations WHERE driver_id = :id")
                .param("id", driverId).update();
        jdbc.sql("DELETE FROM drivers WHERE id = :id")
                .param("id", driverId).update();
    }

    private ConsumerRecord<String, String> orderCreated(String key) {
        var event = new FleetEvents.OrderCreated(eventId, FleetEvents.ORDER_CREATED, FleetEvents.V1,
                Instant.now(), orderId, PICKUP, DELIVERY);
        return new ConsumerRecord<>(FleetEvents.ORDERS_TOPIC, 0, 0, key, json.writeValueAsString(event));
    }

    private ConsumerRecord<String, String> orderCancelled() {
        Instant now = Instant.now();
        var event = new FleetEvents.OrderCancelled(cancellationEventId, FleetEvents.ORDER_CANCELLED,
                FleetEvents.V1, now, orderId, now);
        return new ConsumerRecord<>(FleetEvents.ORDERS_TOPIC, 0, 1,
                orderId.toString(), json.writeValueAsString(event));
    }

    private UUID recordedCancellation() {
        return jdbc.sql("SELECT event_id FROM cancelled_orders WHERE order_id = :id")
                .param("id", orderId).query(UUID.class).single();
    }

    private boolean driverAvailable() {
        return jdbc.sql("SELECT available FROM drivers WHERE id = :id")
                .param("id", driverId).query(Boolean.class).single();
    }

    private OffsetDateTime deadline() {
        return jdbc.sql("SELECT search_deadline_at FROM order_assignment_requests WHERE order_id = ?")
                .param(orderId).query(OffsetDateTime.class).single();
    }

    private void makeRetryDue() {
        jdbc.sql("""
                UPDATE order_assignment_requests
                SET received_at = received_at - INTERVAL '1 minute',
                    search_deadline_at = search_deadline_at - INTERVAL '1 minute',
                    next_attempt_at = clock_timestamp() - INTERVAL '1 second'
                WHERE order_id = :id
                """).param("id", orderId).update();
    }

    private void createFreshDriver() {
        catalog.insertDriver(driverId, "Fleet consumer test driver", true);
        driverState.recordLocation(driverId, PICKUP.latitude().doubleValue(),
                PICKUP.longitude().doubleValue(), OffsetDateTime.now(ZoneOffset.UTC));
        driverState.setAvailable(driverId, true);
    }

    private void assertNoRequest() {
        assertTrue(jdbc.sql("SELECT order_id FROM order_assignment_requests WHERE order_id = :id")
                .param("id", orderId).query(UUID.class).optional().isEmpty());
    }

    private void assertNoOutboxEvent() {
        assertTrue(jdbc.sql("SELECT event_id FROM fleet_outbox WHERE order_id = :id")
                .param("id", orderId).query(UUID.class).optional().isEmpty());
    }
}
