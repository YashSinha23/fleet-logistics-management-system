package com.logisticfleet.fleetassignmentservice.driver;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class FleetSnapshotReader {
    private final JdbcClient db;

    public FleetSnapshotReader(JdbcClient db) {
        this.db = db;
    }

    public enum Activity { ROAMING, WAITING, REPOSITIONING, ON_BREAK, ASSIGNED, DELIVERING, UNAVAILABLE, UNKNOWN }
    public enum GpsHealth { FRESH, STALE, NO_POSITION }
    public record Position(double latitude, double longitude, Instant recordedAt) {}
    public record Driver(UUID driverId, String displayName, String vehicleType, Activity activity,
                         GpsHealth gpsHealth, Position position) {}
    public record Snapshot(Instant asOf, int totalDrivers, Map<Activity, Integer> byActivity,
                           Map<GpsHealth, Integer> byGpsHealth, List<Driver> drivers) {}

    public Snapshot read() {
        // One statement keeps the break clock, GPS ages and counts consistent, even for an empty fleet.
        return db.sql("""
                SELECT clock.as_of, a.driver_id, d.display_name, v.vehicle_type, a.activity,
                       a.latitude, a.longitude, a.recorded_at
                FROM (SELECT statement_timestamp() AS as_of) clock
                LEFT JOIN fleet_driver_activity a ON TRUE
                LEFT JOIN drivers d ON d.id = a.driver_id
                LEFT JOIN vehicles v ON v.driver_id = a.driver_id
                ORDER BY a.driver_id
                """).query(rs -> {
            var drivers = new ArrayList<Driver>();
            var activities = new EnumMap<Activity, Integer>(Activity.class);
            var health = new EnumMap<GpsHealth, Integer>(GpsHealth.class);
            for (var value : Activity.values()) activities.put(value, 0);
            for (var value : GpsHealth.values()) health.put(value, 0);
            rs.next();
            Instant asOf = rs.getTimestamp("as_of").toInstant();
            do {
                UUID id = rs.getObject("driver_id", UUID.class);
                if (id == null) continue;
                Driver driver = driver(rs, asOf);
                activities.merge(driver.activity(), 1, Integer::sum);
                health.merge(driver.gpsHealth(), 1, Integer::sum);
                drivers.add(driver);
            } while (rs.next());
            return new Snapshot(asOf, drivers.size(), activities, health, drivers);
        });
    }

    public record Assignment(UUID assignmentId, UUID orderId, Instant assignedAt, Instant pickupAcceptedAt) {}
    public record Details(Instant asOf, Driver driver, String registrationCode, boolean available,
                          Instant breakUntil, Assignment assignment) {}

    public Optional<Details> details(UUID id) {
        return db.sql("""
                SELECT statement_timestamp() AS as_of, a.*, d.display_name, v.vehicle_type, v.registration_code,
                       d.available AND d.break_until <= statement_timestamp() AND a.assignment_id IS NULL AS available,
                       CASE WHEN d.break_until > statement_timestamp() THEN d.break_until END AS break_end,
                       x.assigned_at, x.pickup_accepted_at
                FROM fleet_driver_activity a JOIN drivers d ON d.id = a.driver_id
                LEFT JOIN vehicles v ON v.driver_id = a.driver_id
                LEFT JOIN assignments x ON x.id = a.assignment_id
                WHERE a.driver_id = ?
                """).param(id).query((rs, row) -> {
            Instant asOf = rs.getTimestamp("as_of").toInstant();
            UUID assignmentId = rs.getObject("assignment_id", UUID.class);
            var pickup = rs.getTimestamp("pickup_accepted_at");
            var end = rs.getTimestamp("break_end");
            Assignment assignment = assignmentId == null ? null : new Assignment(assignmentId,
                    rs.getObject("order_id", UUID.class), rs.getTimestamp("assigned_at").toInstant(),
                    pickup == null ? null : pickup.toInstant());
            return new Details(asOf, driver(rs, asOf), rs.getString("registration_code"),
                    rs.getBoolean("available"), end == null ? null : end.toInstant(), assignment);
        }).optional();
    }

    private static Driver driver(ResultSet rs, Instant asOf) throws SQLException {
        Activity activity = Activity.valueOf(rs.getString("activity"));
        var recorded = rs.getTimestamp("recorded_at");
        Position position = recorded == null || recorded.toInstant().isAfter(asOf) ? null
                : new Position(rs.getDouble("latitude"), rs.getDouble("longitude"), recorded.toInstant());
        return new Driver(rs.getObject("driver_id", UUID.class), rs.getString("display_name"),
                rs.getString("vehicle_type"), activity, classify(activity, position, asOf), position);
    }

    static GpsHealth classify(Activity activity, Position position, Instant asOf) {
        if (position == null) return GpsHealth.NO_POSITION;
        boolean fresh = switch (activity) {
            case ASSIGNED, DELIVERING -> position.recordedAt().isAfter(asOf.minusSeconds(30));
            default -> !position.recordedAt().isBefore(asOf.minusSeconds(DriverRankingService.MAX_LOCATION_AGE_SECONDS));
        };
        return fresh ? GpsHealth.FRESH : GpsHealth.STALE;
    }
}
