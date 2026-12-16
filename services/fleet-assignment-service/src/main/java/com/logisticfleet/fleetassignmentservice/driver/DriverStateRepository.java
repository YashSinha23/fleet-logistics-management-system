package com.logisticfleet.fleetassignmentservice.driver;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.UUID;

@Repository
public class DriverStateRepository {

    private final JdbcClient jdbc;

    public DriverStateRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void setAvailable(UUID driverId, boolean available) {
        jdbc.sql("""
                UPDATE drivers
                SET available = :available
                WHERE id = :driverId
                """)
                .param("available", available)
                .param("driverId", driverId)
                .update();
    }

    public boolean initializeLocation(
            UUID driverId, double latitude, double longitude, OffsetDateTime recordedAt
    ) {
        return jdbc.sql("""
                INSERT INTO driver_locations (driver_id, latitude, longitude, recorded_at)
                VALUES (:driverId, :latitude, :longitude, :recordedAt)
                ON CONFLICT (driver_id) DO NOTHING
                """)
                .param("driverId", driverId)
                .param("latitude", latitude)
                .param("longitude", longitude)
                .param("recordedAt", recordedAt)
                .update() == 1;
    }

    public boolean recordLocation(
            UUID driverId, double latitude, double longitude, OffsetDateTime recordedAt
    ) {
        return jdbc.sql("""
                INSERT INTO driver_locations (driver_id, latitude, longitude, recorded_at)
                VALUES (:driverId, :latitude, :longitude, :recordedAt)
                ON CONFLICT (driver_id) DO UPDATE
                SET latitude = EXCLUDED.latitude,
                    longitude = EXCLUDED.longitude,
                    recorded_at = EXCLUDED.recorded_at
                WHERE EXCLUDED.recorded_at > driver_locations.recorded_at
                """)
                .param("driverId", driverId)
                .param("latitude", latitude)
                .param("longitude", longitude)
                .param("recordedAt", recordedAt)
                .update() == 1;
    }
}