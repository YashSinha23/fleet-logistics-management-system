package com.logisticfleet.trackingservice;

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

import static com.logisticfleet.events.FleetEvents.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class TrackingListenerTests {
    @Autowired JdbcClient db;
    @Autowired JsonMapper json;
    private final UUID driver = UUID.randomUUID(), order = UUID.randomUUID(), assignment = UUID.randomUUID();
    private final Instant now = Instant.now();
    private final BigDecimal lat = BigDecimal.valueOf(40.75), lon = BigDecimal.valueOf(-73.98);

    private ConsumerRecord<String, String> message(UUID key, Object event) {
        return new ConsumerRecord<>(SIMULATION_TOPIC, 0, 0L, key.toString(), json.writeValueAsString(event));
    }

    @Test
    void replayDoesNotDuplicateRawPositionOrOutbox() {
        var listener = new TrackingListener(db, json, mock(ArrivalValidator.class));
        var report = new DriverLocationReported(UUID.randomUUID(), DRIVER_LOCATION_REPORTED, V1, now,
                driver, lat, lon, now, IdleActivity.REPOSITIONING);
        assertThrows(IllegalArgumentException.class, () -> listener.receive(message(order, report)));
        listener.receive(message(driver, report));
        listener.receive(message(driver, report));
        assertEquals("REPOSITIONING", db.sql("SELECT idle_activity FROM driver_location_reports WHERE event_id = ?")
                .param(report.eventId()).query(String.class).single());
        assertEquals(1, db.sql("SELECT count(*) FROM driver_location_reports WHERE driver_id = ?")
                .param(driver).query(Integer.class).single());
        assertEquals(1, db.sql("SELECT count(*) FROM tracking_outbox WHERE event_key = ?")
                .param(driver).query(Integer.class).single());
    }

    @Test
    void deliveryRequiresPickupAndBothArrivalsAreValidatedOnce() {
        var validator = mock(ArrivalValidator.class);
        var customer = UUID.randomUUID();
        when(validator.validate(any(), anyBoolean())).thenReturn(new ArrivalValidator.AcceptedArrival(customer, null));
        var listener = new TrackingListener(db, json, validator);
        var premature = new DeliveryReached(UUID.randomUUID(), DELIVERY_REACHED, V1, now,
                order, assignment, driver, now, lat, lon);
        assertThrows(IllegalStateException.class, () -> listener.receive(message(order, premature)));
        var pickup = new PickupReached(UUID.randomUUID(), PICKUP_REACHED, V1, now,
                order, assignment, driver, now, lat, lon);
        listener.receive(message(order, pickup));
        listener.receive(message(order, pickup));
        var delivery = new DeliveryReached(UUID.randomUUID(), DELIVERY_REACHED, V1, now,
                order, assignment, driver, now, lat, lon);
        listener.receive(message(order, delivery));
        listener.receive(message(order, delivery));
        verify(validator).validate(any(), eq(true));
        verify(validator).validate(any(), eq(false));
        assertEquals(2, db.sql("SELECT count(*) FROM customer_notifications WHERE customer_id = ? AND order_id = ?")
                .param(customer).param(order).query(Integer.class).single());
        assertEquals(2, db.sql("SELECT count(*) FROM tracking_outbox WHERE event_key = ?")
                .param(order).query(Integer.class).single());
    }

    @Test
    void distanceIsMeasuredInMeters() {
        assertEquals(111.2, ArrivalValidator.distance(40, -74, 40.001, -74), 0.1);
    }

    @Test
    void validatedDeliveryWritesOneLabelledRowWithSeparateFeaturesAndOutcomes() {
        var validator = mock(ArrivalValidator.class);
        var customer = UUID.randomUUID();
        when(validator.validate(any(), anyBoolean())).thenReturn(new ArrivalValidator.AcceptedArrival(customer, null));
        var listener = new TrackingListener(db, json, validator);
        var assigned = java.time.OffsetDateTime.parse("2020-07-01T14:00:00Z");
        var context = new TripSummary(assigned.minusSeconds(8), assigned, 40.75, -73.98, 40.74, -73.99);
        when(validator.validate(any(), eq(false))).thenReturn(new ArrivalValidator.AcceptedArrival(customer, context));
        UUID trip = UUID.randomUUID();
        var metrics = new SimulatedTrip(trip, 1800, 200, 300, 45, 20, 15);
        listener.receive(message(order, new PickupReached(UUID.randomUUID(), PICKUP_REACHED, V1,
                now, order, assignment, driver, now, lat, lon)));
        assertEquals(0, db.sql("SELECT count(*) FROM synthetic_trip_summaries WHERE order_id = ?")
                .param(order).query(Integer.class).single());
        var delivery = new DeliveryReached(UUID.randomUUID(), DELIVERY_REACHED, V1, now,
                order, assignment, driver, now, lat, lon, metrics);
        listener.receive(message(order, delivery));
        listener.receive(message(order, delivery));
        listener.receive(message(order, new DeliveryReached(UUID.randomUUID(), DELIVERY_REACHED, V1, now,
                order, assignment, driver, now, lat, lon, metrics)));
        assertEquals(1, db.sql("""
                SELECT count(*) FROM synthetic_trip_features f JOIN synthetic_trip_outcomes o USING (trip_id)
                WHERE trip_id = ? AND f.data_source = 'SIMULATED' AND f.assignment_hour_nyc = 10
                    AND f.assignment_seconds = 8 AND f.road_meters = 1800 AND f.estimated_seconds = 200
                    AND o.actual_seconds = 300 AND o.wait_seconds = 45 AND o.over_estimate_seconds = 100
                    AND o.pickup_delay_seconds = 20 AND o.delivery_delay_seconds = 15
                """).param(trip).query(Integer.class).single());
        assertEquals(0, db.sql("""
                SELECT count(*) FROM information_schema.columns WHERE table_schema = current_schema()
                AND table_name = 'synthetic_trip_features' AND column_name IN ('actual_seconds',
                    'wait_seconds','pickup_delay_seconds','delivery_delay_seconds','completed_at','over_estimate_seconds')
                """).query(Integer.class).single());
    }
}
