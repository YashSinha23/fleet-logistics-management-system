package com.logisticfleet.trackingservice;

import com.logisticfleet.events.TripMessage;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static com.logisticfleet.events.FleetEvents.*;

@Component
@Profile("trip-workers")
class TrackingListener {
    private final JdbcClient db;
    private final JsonMapper json;
    private final ArrivalValidator arrivals;

    TrackingListener(JdbcClient db, JsonMapper json, ArrivalValidator arrivals) {
        this.db = db;
        this.json = json;
        this.arrivals = arrivals;
    }

    @KafkaListener(topics = SIMULATION_TOPIC, groupId = "tracking-reports-v1")
    @Transactional
    public void receive(ConsumerRecord<String, String> record) {
        var e = json.readValue(record.value(), TripMessage.class);
        e.validate(record.key(), true);
        if (db.sql("""
                INSERT INTO tracking_processed_events(consumer_name, event_id)
                VALUES ('tracking-reports-v1', ?) ON CONFLICT DO NOTHING
                """).param(e.eventId()).update() == 0) return;

        if (DRIVER_LOCATION_REPORTED.equals(e.eventType())) {
            if (e.recordedAt().isAfter(Instant.now().plusSeconds(5)))
                throw new IllegalArgumentException("Future location");
            db.sql("""
                    INSERT INTO driver_location_reports(event_id, driver_id, latitude, longitude, recorded_at, idle_activity)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """).param(e.eventId()).param(e.driverId()).param(e.latitude()).param(e.longitude())
                    .param(e.recordedAt().atOffset(ZoneOffset.UTC))
                    .param(e.idleActivity() == null ? null : e.idleActivity().name()).update();
            var update = new DriverLocationUpdated(UUID.randomUUID(), DRIVER_LOCATION_UPDATED, V1, Instant.now(),
                    e.driverId(), e.latitude(), e.longitude(), e.recordedAt(), e.idleActivity());
            enqueue(update.eventId(), e.driverId(), update);
            return;
        }
        boolean pickup = PICKUP_REACHED.equals(e.eventType());
        if (db.sql("SELECT EXISTS(SELECT 1 FROM trip_milestones WHERE assignment_id = ? AND milestone = ?)")
                .param(e.assignmentId()).param(e.eventType()).query(Boolean.class).single()) return;
        if (e.reachedAt().isAfter(Instant.now().plusSeconds(5)))
            throw new IllegalArgumentException("Future arrival");
        if (!pickup && !db.sql("""
                SELECT EXISTS(SELECT 1 FROM trip_milestones WHERE assignment_id = ? AND milestone = 'PickupReached'
                    AND order_id = ? AND driver_id = ? AND reached_at <= ?)
                """).param(e.assignmentId()).param(e.orderId()).param(e.driverId())
                .param(e.reachedAt().atOffset(ZoneOffset.UTC)).query(Boolean.class).single())
            throw new IllegalStateException("Pickup not yet accepted");
        var arrival = arrivals.validate(e, pickup);
        Instant now = Instant.now();
        db.sql("""
                INSERT INTO trip_milestones(event_id, order_id, assignment_id, driver_id, milestone,
                                            latitude, longitude, reached_at, accepted_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """).param(e.eventId()).param(e.orderId()).param(e.assignmentId()).param(e.driverId())
                .param(e.eventType()).param(e.latitude()).param(e.longitude())
                .param(e.reachedAt().atOffset(ZoneOffset.UTC)).param(now.atOffset(ZoneOffset.UTC)).update();
        db.sql("""
                INSERT INTO customer_notifications(id, customer_id, order_id, assignment_id, type, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (assignment_id, type) DO NOTHING
                """).param(e.eventId()).param(arrival.customerId()).param(e.orderId()).param(e.assignmentId())
                .param(pickup ? "PARCEL_PICKED_UP" : "PARCEL_DELIVERED")
                .param(now.atOffset(ZoneOffset.UTC)).update();
        if (!pickup && e.simulatedTrip() != null) arrival.summary().save(db, e);
        UUID id = UUID.randomUUID();
        enqueue(id, e.orderId(), pickup
                ? new DeliveryStarted(id, DELIVERY_STARTED, V1, now, e.orderId(), e.assignmentId(), e.driverId(), now)
                : new DeliveryCompleted(id, DELIVERY_COMPLETED, V1, now, e.orderId(), e.assignmentId(), e.driverId(), now));
    }

    private void enqueue(UUID id, UUID key, Object event) {
        db.sql("INSERT INTO tracking_outbox(event_id, topic, event_key, payload) VALUES (?, ?, ?, CAST(? AS jsonb))")
                .param(id).param(TRACKING_TOPIC).param(key).param(json.writeValueAsString(event)).update();
    }
}
