package com.logisticfleet.trackingservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class StalePositionMonitorTests {
    @Autowired JdbcClient db;
    @Autowired JsonMapper json;

    @Test
    void opensOnceResolvesOnRecoveryAndPreservesHistory() {
        var fleet = mock(ArrivalValidator.class);
        var monitor = new StalePositionMonitor(fleet, db, json);
        UUID assignment = UUID.randomUUID();
        UUID driver = UUID.randomUUID();
        var active = new ArrivalValidator.ActiveAssignment(assignment, UUID.randomUUID(),
                driver, OffsetDateTime.now().minusMinutes(1));
        when(fleet.activeAssignments()).thenReturn(new ArrivalValidator.ActiveAssignment[]{active});

        monitor.reconcile();
        monitor.reconcile();
        assertEquals(1, count(assignment, true));

        when(fleet.activeAssignments()).thenThrow(new IllegalStateException("Fleet unavailable"));
        assertThrows(IllegalStateException.class, monitor::reconcile);
        assertEquals(1, count(assignment, true));
        org.mockito.Mockito.doReturn(new ArrivalValidator.ActiveAssignment[]{active})
                .when(fleet).activeAssignments();

        db.sql("""
                INSERT INTO driver_location_reports(event_id, driver_id, latitude, longitude, recorded_at)
                VALUES (?, ?, 40.75, -73.98, statement_timestamp())
                """).param(UUID.randomUUID()).param(driver).update();
        monitor.reconcile();
        assertEquals(0, count(assignment, true));

        db.sql("UPDATE driver_location_reports SET recorded_at = now() - interval '31 seconds' WHERE driver_id = ?")
                .param(driver).update();
        monitor.reconcile();
        assertEquals(1, count(assignment, true));
        assertEquals(2, count(assignment, false));

        when(fleet.activeAssignments()).thenReturn(new ArrivalValidator.ActiveAssignment[0]);
        monitor.reconcile();
        assertEquals(0, count(assignment, true));
        assertEquals(2, count(assignment, false));
    }

    private int count(UUID assignment, boolean openOnly) {
        return db.sql("""
                SELECT count(*) FROM dispatcher_alerts
                WHERE assignment_id = ? AND (NOT ? OR resolved_at IS NULL)
                """).param(assignment).param(openOnly).query(Integer.class).single();
    }
}
