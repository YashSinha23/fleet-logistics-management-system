package com.logisticfleet.fleetassignmentservice.catalog;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Repository
public class FleetCatalogRepository {

    private final JdbcClient jdbc;

    public FleetCatalogRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record DemoLocation(UUID id, boolean simulated, Double latitude, Double longitude,
                        OffsetDateTime recordedAt, boolean idle) {}

    List<DemoLocation> demoLocations(Set<UUID> ids) {
        return jdbc.sql("""
                SELECT d.id, d.simulated, l.latitude, l.longitude, l.recorded_at,
                       d.available AND d.break_until <= statement_timestamp() AND NOT EXISTS (
                           SELECT 1 FROM assignments a WHERE a.driver_id = d.id AND a.status = 'ACTIVE'
                       ) AS idle
                FROM drivers d LEFT JOIN driver_locations l ON l.driver_id = d.id
                WHERE d.id IN (:ids)
                """).param("ids", ids).query(DemoLocation.class).list();
    }

    public int insertDriver(UUID id, String displayName, boolean simulated) {
        return jdbc.sql("""
                INSERT INTO drivers (id, display_name, simulated)
                VALUES (:id, :displayName, :simulated)
                ON CONFLICT (id) DO NOTHING
                """)
                .param("id", id)
                .param("displayName", displayName)
                .param("simulated", simulated)
                .update();
    }

    public int insertVehicle(
            UUID id, UUID driverId, String registrationCode, String vehicleType
    ) {
        return jdbc.sql("""
                INSERT INTO vehicles (id, driver_id, registration_code, vehicle_type)
                VALUES (:id, :driverId, :registrationCode, :vehicleType)
                ON CONFLICT (id) DO NOTHING
                """)
                .param("id", id)
                .param("driverId", driverId)
                .param("registrationCode", registrationCode)
                .param("vehicleType", vehicleType)
                .update();
    }
}