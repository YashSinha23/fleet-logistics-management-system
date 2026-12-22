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
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class OrderCreatedListenerTests {

    private static final FleetEvents.Coordinates PICKUP =
            new FleetEvents.Coordinates(new BigDecimal("-41.2865"), new BigDecimal("174.7762"));
    private static final FleetEvents.Coordinates DELIVERY =
            new FleetEvents.Coordinates(new BigDecimal("-41.2900"), new BigDecimal("174.7800"));

    @Autowired private OrderCreatedHandler handler;
    @Autowired private FleetCatalogRepository catalog;
    @Autowired private DriverStateRepository driverState;
    @Autowired private JdbcClient jdbc;
    @Autowired private JsonMapper json;
    @MockitoSpyBean private AssignmentService assignmentService;

    private final UUID orderId = UUID.randomUUID();
    private final UUID eventId = UUID.randomUUID();
    private final UUID driverId = UUID.randomUUID();

    @Test
    void assignsOnceWhenAnOrderCreatedEventIsDeliveredTwice() {
        createFreshDriver();
        var record = orderCreated(orderId.toString());
        var listener = new OrderCreatedListener(json, handler);

        listener.receive(record);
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
    }

    @Test
    void keepsUnassignedRequestForLaterRecovery() {
        var listener = new OrderCreatedListener(json, handler);

        listener.receive(orderCreated(orderId.toString()));

        assertTrue(jdbc.sql("""
                SELECT assignment_id IS NULL
                FROM order_assignment_requests
                WHERE order_id = :orderId AND event_id = :eventId
                  AND payload ->> 'eventType' = 'OrderCreated'
                """).param("orderId", orderId).param("eventId", eventId)
                .query(Boolean.class).single());
    }

    @Test
    void rollsBackRequestWhenAssignmentProcessingFails() {
        doThrow(new IllegalStateException("Assignment unavailable"))
                .when(assignmentService).assignDriver(eq(orderId), anyDouble(), anyDouble());
        var listener = new OrderCreatedListener(json, handler);

        assertThrows(IllegalStateException.class, () -> listener.receive(orderCreated(orderId.toString())));

        assertNoRequest();
    }

    @Test
    void rejectsMismatchedKafkaKeyBeforeSavingARequest() {
        var listener = new OrderCreatedListener(json, handler);

        assertThrows(IllegalArgumentException.class, () -> listener.receive(orderCreated(UUID.randomUUID().toString())));

        assertNoRequest();
    }

    @AfterEach
    void removeTestData() {
        jdbc.sql("DELETE FROM order_assignment_requests WHERE order_id = :id")
                .param("id", orderId).update();
        jdbc.sql("DELETE FROM assignments WHERE order_id = :id")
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
}
