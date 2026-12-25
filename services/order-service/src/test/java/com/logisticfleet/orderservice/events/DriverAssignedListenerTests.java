package com.logisticfleet.orderservice.events;

import com.logisticfleet.events.FleetEvents;
import com.logisticfleet.orderservice.order.Order;
import com.logisticfleet.orderservice.order.OrderRepository;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DriverAssignedListenerTests {

    private static final Order.Location LOCATION = new Order.Location(
            "Midtown test", new BigDecimal("40.7527"), new BigDecimal("-73.9842"));
    private static final FleetEvents.Coordinates POINT =
            new FleetEvents.Coordinates(LOCATION.latitude(), LOCATION.longitude());

    @Autowired private OrderRepository orders;
    @Autowired private JdbcClient jdbc;
    @Autowired private JsonMapper json;

    private final UUID customerId = UUID.randomUUID();
    private final UUID eventId = UUID.randomUUID();

    @Test
    void assignsPendingOrderOnceWhenEventIsDeliveredTwice() {
        Order order = orders.create(customerId, LOCATION, LOCATION);
        var record = driverAssigned(order.id(), order.id().toString());
        var listener = new DriverAssignedListener(json, orders);

        listener.receive(record);
        Order assigned = orders.findById(order.id()).orElseThrow();
        listener.receive(record);

        assertEquals(Order.Status.ASSIGNED, assigned.status());
        assertEquals(assigned, orders.findById(order.id()).orElseThrow());
        assertEquals(1L, receiptCount());
    }

    @Test
    void lateAssignmentLeavesTheOrderCancelled() {
        Order order = orders.create(customerId, LOCATION, LOCATION);
        Order cancelled = orders.cancelPendingForCustomer(order.id(), customerId).orElseThrow();

        var listener = new DriverAssignedListener(json, orders);
        listener.receive(driverAssigned(order.id(), order.id().toString()));

        assertEquals(cancelled, orders.findById(order.id()).orElseThrow());
        assertEquals(1L, receiptCount());
    }

    @Test
    void rejectsMismatchedKafkaKeyBeforeRecordingTheEvent() {
        Order order = orders.create(customerId, LOCATION, LOCATION);
        var listener = new DriverAssignedListener(json, orders);

        assertThrows(IllegalArgumentException.class,
                () -> listener.receive(driverAssigned(order.id(), UUID.randomUUID().toString())));

        assertEquals(Order.Status.PENDING, orders.findById(order.id()).orElseThrow().status());
        assertEquals(0L, receiptCount());
    }

    @Test
    void onlyMatchingAssignmentCanAdvanceThroughBothStates() {
        var order = orders.create(customerId, LOCATION, LOCATION);
        UUID assignment = UUID.randomUUID(), driver = UUID.randomUUID();
        orders.applyDriverAssigned(eventId, order.id(), assignment, driver);
        var projection = new TripProjection(jdbc, json);
        Instant now = Instant.now();
        var pickup = new FleetEvents.DeliveryStarted(UUID.randomUUID(), FleetEvents.DELIVERY_STARTED, 1,
                now, order.id(), assignment, driver, now);
        var completed = new FleetEvents.DeliveryCompleted(UUID.randomUUID(), FleetEvents.DELIVERY_COMPLETED, 1,
                now, order.id(), assignment, driver, now);
        var wrong = new FleetEvents.DeliveryStarted(UUID.randomUUID(), FleetEvents.DELIVERY_STARTED, 1,
                now, order.id(), UUID.randomUUID(), driver, now);
        java.util.function.Consumer<Object> send = event -> projection.receive(new ConsumerRecord<>(
                FleetEvents.TRACKING_TOPIC, 0, 0L, order.id().toString(), json.writeValueAsString(event)));
        send.accept(wrong);
        assertEquals(Order.Status.ASSIGNED, orders.findById(order.id()).orElseThrow().status());
        send.accept(pickup);
        assertEquals(Order.Status.IN_TRANSIT, orders.findById(order.id()).orElseThrow().status());
        send.accept(completed);
        send.accept(pickup);
        assertEquals(Order.Status.DELIVERED, orders.findById(order.id()).orElseThrow().status());
    }

    private ConsumerRecord<String, String> driverAssigned(UUID orderId, String key) {
        var event = new FleetEvents.DriverAssigned(eventId, FleetEvents.DRIVER_ASSIGNED, FleetEvents.V1,
                Instant.now(), orderId, UUID.randomUUID(), UUID.randomUUID(),
                POINT, POINT, POINT, BigDecimal.ZERO);
        return new ConsumerRecord<>(FleetEvents.FLEET_TOPIC, 0, 0, key, json.writeValueAsString(event));
    }

    private long receiptCount() {
        return jdbc.sql("SELECT COUNT(*) FROM processed_driver_assigned_events WHERE event_id = :id")
                .param("id", eventId).query(Long.class).single();
    }
}
