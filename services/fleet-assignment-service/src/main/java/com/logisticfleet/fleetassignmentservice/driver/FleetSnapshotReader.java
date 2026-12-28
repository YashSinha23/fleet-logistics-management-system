package com.logisticfleet.fleetassignmentservice.driver;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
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
                Activity activity = Activity.valueOf(rs.getString("activity"));
                var recorded = rs.getTimestamp("recorded_at");
                Position position = recorded == null || recorded.toInstant().isAfter(asOf) ? null
                        : new Position(rs.getDouble("latitude"), rs.getDouble("longitude"), recorded.toInstant());
                GpsHealth gps = classify(activity, position, asOf);
                activities.merge(activity, 1, Integer::sum);
                health.merge(gps, 1, Integer::sum);
                drivers.add(new Driver(id, rs.getString("display_name"), rs.getString("vehicle_type"),
                        activity, gps, position));
            } while (rs.next());
            return new Snapshot(asOf, drivers.size(), activities, health, drivers);
        });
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
