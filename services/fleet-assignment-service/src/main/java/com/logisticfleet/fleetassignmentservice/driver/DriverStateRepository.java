package com.logisticfleet.fleetassignmentservice.driver;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.List;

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
                INSERT INTO driver_locations (driver_id, latitude, longitude, recorded_at, h3_cell)
                VALUES (:driverId, :latitude, :longitude, :recordedAt, :cell)
                ON CONFLICT (driver_id) DO NOTHING
                """)
                .param("driverId", driverId)
                .param("latitude", latitude)
                .param("longitude", longitude)
                .param("cell", DriverCells.cell(latitude, longitude))
                .param("recordedAt", recordedAt)
                .update() == 1;
    }

    public boolean recordLocation(
            UUID driverId, double latitude, double longitude, OffsetDateTime recordedAt
    ) {
        return jdbc.sql("""
                INSERT INTO driver_locations (driver_id, latitude, longitude, recorded_at, h3_cell)
                VALUES (:driverId, :latitude, :longitude, :recordedAt, :cell)
                ON CONFLICT (driver_id) DO UPDATE
                SET latitude = EXCLUDED.latitude,
                    longitude = EXCLUDED.longitude,
                    h3_cell = EXCLUDED.h3_cell,
                    idle_activity = NULL,
                    recorded_at = EXCLUDED.recorded_at
                WHERE EXCLUDED.recorded_at > driver_locations.recorded_at
                """)
                .param("driverId", driverId)
                .param("latitude", latitude)
                .param("longitude", longitude)
                .param("cell", DriverCells.cell(latitude, longitude))
                .param("recordedAt", recordedAt)
                .update() == 1;
    }

    public List<AvailableDriver> findAvailableWithLocationBetween(
            OffsetDateTime earliest, OffsetDateTime asOf, List<Long> cells
    ) {
        var query = jdbc.sql("""
            SELECT d.id AS driver_id, l.latitude, l.longitude
            FROM drivers d
            JOIN driver_locations l ON l.driver_id = d.id
            WHERE d.available = TRUE AND d.break_until <= statement_timestamp()
              AND l.recorded_at BETWEEN :earliest AND :asOf
              AND NOT EXISTS (
                  SELECT 1
                  FROM assignments a
                  WHERE a.driver_id = d.id
                    AND a.status = 'ACTIVE'
              )
            """ + (cells.isEmpty() ? "" : " AND (l.h3_cell IN (:cells) OR l.h3_cell IS NULL)"));
        if (!cells.isEmpty()) query.param("cells", cells);
        return query.param("earliest", earliest)
                .param("asOf", asOf)
                .query((rs, rowNum) -> new AvailableDriver(
                        rs.getObject("driver_id", UUID.class),
                        rs.getDouble("latitude"),
                        rs.getDouble("longitude")))
                .list();
    }

    public record AvailableDriver(UUID driverId, double latitude, double longitude) {
    }
}