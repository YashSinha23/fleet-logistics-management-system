package com.logisticfleet.fleetassignmentservice.catalog;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class FleetCatalogRepository {

    private final JdbcClient jdbc;

    public FleetCatalogRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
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