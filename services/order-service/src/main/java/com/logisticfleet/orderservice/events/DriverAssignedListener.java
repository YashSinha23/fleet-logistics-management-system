package com.logisticfleet.orderservice.events;

import com.logisticfleet.events.FleetEvents;
import com.logisticfleet.orderservice.order.OrderRepository;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@Profile("order-assignment-consumer")
class DriverAssignedListener {

    private final JsonMapper json;
    private final OrderRepository orders;

    DriverAssignedListener(JsonMapper json, OrderRepository orders) {
        this.json = json;
        this.orders = orders;
    }

    @KafkaListener(id = "order-driver-assigned", topics = FleetEvents.FLEET_TOPIC,
            groupId = "${spring.kafka.consumer.group-id}")
    public void receive(ConsumerRecord<String, String> record) {
        String payload = record.value();
        if (payload == null) {
            throw new IllegalArgumentException("DriverAssigned payload is required");
        }

        var event = json.readValue(payload, FleetEvents.DriverAssigned.class);
        if (event == null || !FleetEvents.DRIVER_ASSIGNED.equals(event.eventType())
                || event.schemaVersion() != FleetEvents.V1
                || event.eventId() == null || event.orderId() == null || event.occurredAt() == null
                || event.assignmentId() == null || event.driverId() == null
                || event.pickup() == null || event.delivery() == null || event.driverStart() == null
                || event.straightLineDistanceMeters() == null) {
            throw new IllegalArgumentException("Expected a valid DriverAssigned v1 event");
        }
        if (!event.orderId().toString().equals(record.key())) {
            throw new IllegalArgumentException("The Kafka key must match the DriverAssigned order ID");
        }

        orders.applyDriverAssigned(event.eventId(), event.orderId(), event.assignmentId(), event.driverId());
    }
}
