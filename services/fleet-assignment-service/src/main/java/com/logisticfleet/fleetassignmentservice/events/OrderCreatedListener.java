package com.logisticfleet.fleetassignmentservice.events;

import com.logisticfleet.events.FleetEvents;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;

@Component
@Profile("fleet-order-consumer")
class OrderCreatedListener {

    private static final BigDecimal MAX_LATITUDE = BigDecimal.valueOf(90);
    private static final BigDecimal MAX_LONGITUDE = BigDecimal.valueOf(180);

    private final JsonMapper json;
    private final OrderCreatedHandler handler;

    OrderCreatedListener(JsonMapper json, OrderCreatedHandler handler) {
        this.json = json;
        this.handler = handler;
    }

    @KafkaListener(id = "fleet-order-created", topics = FleetEvents.ORDERS_TOPIC,
            groupId = "${spring.kafka.consumer.group-id}")
    public void receive(ConsumerRecord<String, String> record) {
        String payload = record.value();
        if (payload == null) {
            throw new IllegalArgumentException("OrderCreated payload is required");
        }

        var event = json.readValue(payload, FleetEvents.OrderCreated.class);
        if (event == null || !FleetEvents.ORDER_CREATED.equals(event.eventType())
                || event.schemaVersion() != FleetEvents.V1
                || event.eventId() == null || event.orderId() == null || event.occurredAt() == null
                || !validCoordinates(event.pickup()) || !validCoordinates(event.delivery())) {
            throw new IllegalArgumentException("Expected a valid OrderCreated v1 event");
        }
        if (!event.orderId().toString().equals(record.key())) {
            throw new IllegalArgumentException("The Kafka key must match the OrderCreated order ID");
        }

        handler.handle(event, payload);
    }

    private static boolean validCoordinates(FleetEvents.Coordinates point) {
        return point != null
                && point.latitude() != null && point.latitude().abs().compareTo(MAX_LATITUDE) <= 0
                && point.longitude() != null && point.longitude().abs().compareTo(MAX_LONGITUDE) <= 0;
    }
}
