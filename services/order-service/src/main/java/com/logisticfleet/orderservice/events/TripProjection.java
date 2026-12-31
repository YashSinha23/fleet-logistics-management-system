package com.logisticfleet.orderservice.events;

import com.logisticfleet.events.TripMessage;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import static com.logisticfleet.events.FleetEvents.*;

@Component
@Profile("trip-workers & order-assignment-consumer")
class TripProjection {
    private final JdbcClient db;
    private final JsonMapper json;

    TripProjection(JdbcClient db, JsonMapper json) {
        this.db = db;
        this.json = json;
    }

    @KafkaListener(topics = TRACKING_TOPIC, groupId = "order-trip-projection-v1")
    @Transactional
    public void receive(ConsumerRecord<String, String> record) {
        var event = json.readValue(record.value(), TripMessage.class);
        event.validate(record.key(), false);
        if (DRIVER_LOCATION_UPDATED.equals(event.eventType())) return;
        boolean pickup = DELIVERY_STARTED.equals(event.eventType());
        // The matching assignment and preceding state form the idempotency guard.
        int changed = db.sql("""
                UPDATE orders SET status = ?, updated_at = clock_timestamp()
                WHERE id = ? AND assignment_id = ? AND driver_id = ? AND status = ?
                """).param(pickup ? "IN_TRANSIT" : "DELIVERED").param(event.orderId())
                .param(event.assignmentId()).param(event.driverId())
                .param(pickup ? "ASSIGNED" : "IN_TRANSIT").update();
        if (changed == 0) return;

        // Use the trusted milestone time, independent of Kafka replay or consumer lag.
        var accepted = event.acceptedAt().atOffset(java.time.ZoneOffset.UTC);
        if (pickup) {
            db.sql("""
                    INSERT INTO order_eta_outcomes (order_id, assignment_id, pickup_accepted_at)
                    SELECT order_id, ?, ? FROM order_initial_quotes WHERE order_id = ?
                    """).param(event.assignmentId()).param(accepted).param(event.orderId()).update();
        } else {
            db.sql("""
                    UPDATE order_eta_outcomes SET delivery_accepted_at = ?
                    WHERE order_id = ? AND assignment_id = ? AND delivery_accepted_at IS NULL
                    """).param(accepted).param(event.orderId()).param(event.assignmentId()).update();
        }
    }
}
