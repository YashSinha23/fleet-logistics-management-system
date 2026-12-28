package com.logisticfleet.fleetassignmentservice.events;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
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
import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Transactional
class DriverActivityTests {
    @Autowired JdbcClient db;
    private final JsonMapper json = JsonMapper.builder().build();
    private final UUID driver = UUID.randomUUID(), order = UUID.randomUUID(), assignment = UUID.randomUUID();
    private final Instant now = Instant.now();

    @BeforeEach
    void setup() {
        db.sql("INSERT INTO drivers(id, display_name, simulated, available) VALUES (?, 'Activity test', true, true)")
                .param(driver).update();
    }

    private String activity() {
        return db.sql("SELECT activity FROM fleet_driver_activity WHERE driver_id = ?")
                .param(driver).query(String.class).single();
    }

    private void receive(UUID key, Object event) {
        new TripProjection(db, json).receive(new ConsumerRecord<>(TRACKING_TOPIC, 0, 0L,
                key.toString(), json.writeValueAsString(event)));
    }

    private DriverLocationUpdated fix(Instant recorded, IdleActivity activity) {
        return new DriverLocationUpdated(UUID.randomUUID(), DRIVER_LOCATION_UPDATED, V1, now,
                driver, BigDecimal.valueOf(40.75), BigDecimal.valueOf(-73.98), recorded, activity);
    }

    @Test
    void activityFollowsLatestFixAndBreakOverridesIdle() {
        assertEquals("UNKNOWN", activity());
        db.sql("INSERT INTO driver_locations(driver_id,latitude,longitude,recorded_at) VALUES (?,0,0,'epoch')")
                .param(driver).update();
        var latest = fix(now.minusSeconds(100), IdleActivity.WAITING);
        receive(driver, latest);
        receive(driver, latest);
        receive(driver, fix(now.minusSeconds(110), IdleActivity.ROAMING));
        assertEquals("WAITING", activity());
        receive(driver, fix(now.minusSeconds(5), IdleActivity.REPOSITIONING));
        assertEquals("REPOSITIONING", activity());
        db.sql("UPDATE drivers SET break_until = now() + interval '1 minute' WHERE id = ?").param(driver).update();
        assertEquals("ON_BREAK", activity());
        db.sql("UPDATE drivers SET break_until = now() - interval '1 minute' WHERE id = ?").param(driver).update();
        receive(driver, fix(now, null));
        assertEquals("UNKNOWN", activity());
    }

    @Test
    void onlyAcceptedPickupForActiveAssignmentStartsDelivery() {
        db.sql("""
                INSERT INTO assignments(id, order_id, driver_id, distance_km, driver_start_latitude, driver_start_longitude)
                VALUES (?,?,?,0,40,-73)
                """).param(assignment).param(order).param(driver).update();
        assertEquals("ASSIGNED", activity());
        receive(order, new DeliveryStarted(UUID.randomUUID(), DELIVERY_STARTED, V1, now, order,
                UUID.randomUUID(), driver, now));
        assertEquals("ASSIGNED", activity());
        var pickup = new DeliveryStarted(UUID.randomUUID(), DELIVERY_STARTED, V1, now, order, assignment, driver, now);
        receive(order, pickup);
        receive(order, pickup);
        assertEquals("DELIVERING", activity());
        receive(order, new DeliveryCompleted(UUID.randomUUID(), DELIVERY_COMPLETED, V1, now, order, assignment, driver, now));
        receive(order, new DeliveryStarted(UUID.randomUUID(), DELIVERY_STARTED, V1, now, order, assignment, driver, now));
        assertEquals("UNKNOWN", activity());
    }
}
