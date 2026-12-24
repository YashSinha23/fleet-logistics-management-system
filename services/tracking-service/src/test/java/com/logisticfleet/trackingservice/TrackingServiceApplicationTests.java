package com.logisticfleet.trackingservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("test")
class TrackingServiceApplicationTests {
    @Test
    void flywayCreatesTrackingStorage(@Autowired JdbcClient jdbc) {
        assertEquals(4, jdbc.sql("""
                SELECT count(*) FROM information_schema.tables
                WHERE table_schema = current_schema() AND table_name IN
                    ('driver_location_reports', 'trip_milestones', 'tracking_processed_events', 'tracking_outbox')
                """).query(Integer.class).single());
    }
}
