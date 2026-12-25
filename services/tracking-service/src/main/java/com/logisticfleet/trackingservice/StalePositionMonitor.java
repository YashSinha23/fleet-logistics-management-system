package com.logisticfleet.trackingservice;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@Profile("trip-workers")
class StalePositionMonitor {
    private final ArrivalValidator fleet;
    private final JdbcClient db;
    private final JsonMapper json;

    StalePositionMonitor(ArrivalValidator fleet, JdbcClient db, JsonMapper json) {
        this.fleet = fleet;
        this.db = db;
        this.json = json;
    }

    @Scheduled(fixedDelay = 5000)
    public void reconcile() {
        // A failed Fleet read must leave the inbox intact. Only reconcile a complete snapshot.
        var active = fleet.activeAssignments();
        db.sql("""
                WITH snapshot AS (
                    SELECT * FROM jsonb_to_recordset(CAST(:active AS jsonb))
                    AS a("assignmentId" uuid, "orderId" uuid, "driverId" uuid, "assignedAt" timestamptz)
                ), stale AS MATERIALIZED (
                    SELECT a.* FROM snapshot a
                    WHERE a."assignedAt" <= statement_timestamp() - interval '30 seconds'
                    AND NOT EXISTS (
                        SELECT 1 FROM driver_location_reports r
                        WHERE r.driver_id = a."driverId"
                        AND r.recorded_at >= a."assignedAt"
                        AND r.recorded_at > statement_timestamp() - interval '30 seconds'
                    )
                    AND NOT EXISTS (
                        SELECT 1 FROM trip_milestones m
                        WHERE m.assignment_id = a."assignmentId" AND m.milestone = 'DeliveryReached'
                    )
                ), opened AS (
                    INSERT INTO dispatcher_alerts(order_id, assignment_id, driver_id, opened_at)
                    SELECT "orderId", "assignmentId", "driverId", statement_timestamp() FROM stale
                    ON CONFLICT (assignment_id) WHERE resolved_at IS NULL DO NOTHING
                )
                UPDATE dispatcher_alerts
                SET resolved_at = statement_timestamp()
                WHERE resolved_at IS NULL
                AND NOT EXISTS (SELECT 1 FROM stale WHERE "assignmentId" = dispatcher_alerts.assignment_id)
                """).param("active", json.writeValueAsString(active)).update();
    }
}
