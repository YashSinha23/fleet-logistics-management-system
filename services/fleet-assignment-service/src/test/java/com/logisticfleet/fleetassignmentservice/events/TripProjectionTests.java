package com.logisticfleet.fleetassignmentservice.events;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.UUID;
import static com.logisticfleet.events.FleetEvents.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
@ActiveProfiles("test")
class TripProjectionTests {
    @Autowired JdbcClient db;
    @Autowired JsonMapper json;

    @Test
    void replayCannotReleaseDriverTwice() {
        UUID driver = UUID.randomUUID(), order = UUID.randomUUID(), assignment = UUID.randomUUID();
        db.sql("INSERT INTO drivers(id, display_name, simulated) VALUES (?, 'Trip test', true)")
                .param(driver).update();
        db.sql("""
                INSERT INTO assignments(id, order_id, driver_id, distance_km,
                    driver_start_latitude, driver_start_longitude) VALUES (?, ?, ?, 1, 40, -74)
                """).param(assignment).param(order).param(driver).update();
        var event = new DeliveryCompleted(UUID.randomUUID(), DELIVERY_COMPLETED, V1,
                Instant.now(), order, assignment, driver, Instant.now());
        var record = new ConsumerRecord<>(TRACKING_TOPIC, 0, 0L, order.toString(), json.writeValueAsString(event));
        var projection = new TripProjection(db, json);
        projection.receive(record);
        assertEquals("COMPLETED", db.sql("SELECT status FROM assignments WHERE id = ?")
                .param(assignment).query(String.class).single());
        assertTrue(db.sql("SELECT available FROM drivers WHERE id = ?").param(driver).query(Boolean.class).single());
        db.sql("UPDATE drivers SET available = false WHERE id = ?").param(driver).update();
        projection.receive(record);
        assertFalse(db.sql("SELECT available FROM drivers WHERE id = ?").param(driver).query(Boolean.class).single());
    }
}
