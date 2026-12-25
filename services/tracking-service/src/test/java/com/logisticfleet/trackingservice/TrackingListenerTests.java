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
                driver, lat, lon, now);
        assertThrows(IllegalArgumentException.class, () -> listener.receive(message(order, report)));
        listener.receive(message(driver, report));
        listener.receive(message(driver, report));
        assertEquals(1, db.sql("SELECT count(*) FROM driver_location_reports WHERE driver_id = ?")
                .param(driver).query(Integer.class).single());
        assertEquals(1, db.sql("SELECT count(*) FROM tracking_outbox WHERE event_key = ?")
                .param(driver).query(Integer.class).single());
    }

    @Test
    void deliveryRequiresPickupAndBothArrivalsAreValidatedOnce() {
        var validator = mock(ArrivalValidator.class);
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
        assertEquals(2, db.sql("SELECT count(*) FROM tracking_outbox WHERE event_key = ?")
                .param(order).query(Integer.class).single());
    }

    @Test
    void distanceIsMeasuredInMeters() {
        assertEquals(111.2, ArrivalValidator.distance(40, -74, 40.001, -74), 0.1);
    }
}
