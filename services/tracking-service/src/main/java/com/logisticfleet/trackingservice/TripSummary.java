package com.logisticfleet.trackingservice;

import com.logisticfleet.events.TripMessage;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

// Validated operational facts come from Order and Fleet, timing measurements from Simulation.
record TripSummary(OffsetDateTime createdAt, OffsetDateTime assignedAt,
                   double pickupLatitude, double pickupLongitude,
                   double deliveryLatitude, double deliveryLongitude) {
    void save(JdbcClient db, TripMessage delivery) {
        var m = delivery.simulatedTrip();
        db.sql("""
                INSERT INTO synthetic_trip_summaries (
                    trip_id, assignment_id, order_id, driver_id, delivery_event_id,
                    order_created_at, assigned_at, pickup_latitude, pickup_longitude,
                    delivery_latitude, delivery_longitude, road_meters, estimated_seconds,
                    actual_seconds, wait_seconds, pickup_delay_seconds, delivery_delay_seconds, completed_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """).param(m.tripId()).param(delivery.assignmentId()).param(delivery.orderId())
                .param(delivery.driverId()).param(delivery.eventId()).param(createdAt).param(assignedAt)
                .param(pickupLatitude).param(pickupLongitude).param(deliveryLatitude).param(deliveryLongitude)
                .param(m.roadMeters()).param(m.estimatedSeconds()).param(m.actualSeconds())
                .param(m.waitSeconds()).param(m.pickupDelaySeconds()).param(m.deliveryDelaySeconds())
                .param(delivery.reachedAt().atOffset(ZoneOffset.UTC)).update();
    }
}
