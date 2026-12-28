package com.logisticfleet.fleetassignmentservice.events;

import com.logisticfleet.fleetassignmentservice.driver.DriverCells;

import com.logisticfleet.events.TripMessage;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import java.time.ZoneOffset;

import static com.logisticfleet.events.FleetEvents.*;

@Component
@Profile("trip-workers & fleet-order-consumer")
class TripProjection {
    private final JdbcClient db;
    private final JsonMapper json;

    TripProjection(JdbcClient db, JsonMapper json) {
        this.db = db;
        this.json = json;
    }

    @KafkaListener(topics = TRACKING_TOPIC, groupId = "fleet-trip-projection-v1")
    @Transactional
    public void receive(ConsumerRecord<String, String> record) {
        var event = json.readValue(record.value(), TripMessage.class);
        event.validate(record.key(), false);
        if (db.sql("INSERT INTO processed_tracking_events(event_id) VALUES (?) ON CONFLICT DO NOTHING")
                .param(event.eventId()).update() == 0) return;
        if (DELIVERY_STARTED.equals(event.eventType())) {
            db.sql("""
                    UPDATE assignments SET pickup_accepted_at = ?
                    WHERE id = ? AND order_id = ? AND driver_id = ? AND status = 'ACTIVE'
                      AND pickup_accepted_at IS NULL
                    """).param(event.acceptedAt().atOffset(ZoneOffset.UTC))
                    .param(event.assignmentId()).param(event.orderId()).param(event.driverId()).update();
            return;
        }
        if (DRIVER_LOCATION_UPDATED.equals(event.eventType())) {
            db.sql("""
                    UPDATE driver_locations l SET latitude = ?, longitude = ?, h3_cell = ?, recorded_at = ?, idle_activity = ?
                    FROM drivers d WHERE d.id = l.driver_id AND d.simulated
                    AND l.driver_id = ? AND l.recorded_at < ?
                    """).param(event.latitude()).param(event.longitude())
                    .param(DriverCells.cell(event.latitude().doubleValue(), event.longitude().doubleValue()))
                    .param(event.recordedAt().atOffset(ZoneOffset.UTC))
                    .param(event.idleActivity() == null ? null : event.idleActivity().name())
                    .param(event.driverId())
                    .param(event.recordedAt().atOffset(ZoneOffset.UTC)).update();
            return;
        }
        db.sql("""
                WITH finished AS (
                    UPDATE assignments SET status = 'COMPLETED', ended_at = clock_timestamp()
                    WHERE id = ? AND order_id = ? AND driver_id = ? AND status = 'ACTIVE'
                    RETURNING driver_id
                )
                UPDATE drivers SET available = TRUE FROM finished WHERE drivers.id = finished.driver_id
                """).param(event.assignmentId()).param(event.orderId()).param(event.driverId()).update();
    }
}
