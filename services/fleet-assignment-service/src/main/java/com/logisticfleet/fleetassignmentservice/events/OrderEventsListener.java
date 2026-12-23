package com.logisticfleet.fleetassignmentservice.events;

import com.logisticfleet.events.FleetEvents;
import com.logisticfleet.fleetassignmentservice.assignment.AssignmentService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.ZoneOffset;
import java.util.UUID;

@Component
@Profile("fleet-order-consumer")
class OrderEventsListener {

    private static final BigDecimal MAX_LATITUDE = BigDecimal.valueOf(90);
    private static final BigDecimal MAX_LONGITUDE = BigDecimal.valueOf(180);

    private final JsonMapper json;
    private final OrderCreatedHandler handler;
    private final AssignmentService assignments;

    OrderEventsListener(JsonMapper json, OrderCreatedHandler handler, AssignmentService assignments) {
        this.json = json;
        this.handler = handler;
        this.assignments = assignments;
    }

    @KafkaListener(id = "fleet-order-events", topics = FleetEvents.ORDERS_TOPIC,
            groupId = "${spring.kafka.consumer.group-id}")
    public void receive(ConsumerRecord<String, String> record) {
        String payload = record.value();
        if (payload == null) {
            throw new IllegalArgumentException("Order event payload is required");
        }

        var envelope = json.readTree(payload);
        if (envelope == null || !envelope.isObject()) {
            throw new IllegalArgumentException("Expected an order event JSON object");
        }
        switch (envelope.path("eventType").asString()) {
            case FleetEvents.ORDER_CREATED -> handleCreated(
                    json.readValue(payload, FleetEvents.OrderCreated.class), record.key(), payload);
            case FleetEvents.ORDER_CANCELLED -> handleCancelled(
                    json.readValue(payload, FleetEvents.OrderCancelled.class), record.key());
            default -> throw new IllegalArgumentException("Unsupported order event type");
        }
    }

    private void handleCreated(FleetEvents.OrderCreated event, String key, String payload) {
        if (event.schemaVersion() != FleetEvents.V1
                || event.eventId() == null || event.orderId() == null || event.occurredAt() == null
                || !validCoordinates(event.pickup()) || !validCoordinates(event.delivery())) {
            throw new IllegalArgumentException("Expected a valid OrderCreated v1 event");
        }

        validateKey(event.orderId(), key);
        handler.handle(event, payload);
    }

    private void handleCancelled(FleetEvents.OrderCancelled event, String key) {
        if (event.schemaVersion() != FleetEvents.V1
                || event.eventId() == null || event.orderId() == null
                || event.occurredAt() == null || event.cancelledAt() == null) {
            throw new IllegalArgumentException("Expected a valid OrderCancelled v1 event");
        }

        validateKey(event.orderId(), key);
        assignments.cancelOrder(event.orderId(), event.eventId(), event.cancelledAt().atOffset(ZoneOffset.UTC));
    }

    private static void validateKey(UUID orderId, String key) {
        if (!orderId.toString().equals(key)) {
            throw new IllegalArgumentException("The Kafka key must match the event's order ID");
        }
    }

    private static boolean validCoordinates(FleetEvents.Coordinates point) {
        return point != null
                && point.latitude() != null && point.latitude().abs().compareTo(MAX_LATITUDE) <= 0
                && point.longitude() != null && point.longitude().abs().compareTo(MAX_LONGITUDE) <= 0;
    }
}
