package com.logisticfleet.fleetassignmentservice.catalog;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
class SimulationCatalogController {
    private final JdbcClient jdbc;

    SimulationCatalogController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Active(UUID driverId, UUID assignmentId) {}

    @GetMapping("/internal/v1/simulated-drivers/active")
    List<Active> active() {
        return jdbc.sql("""
                SELECT a.driver_id, a.id AS assignment_id FROM assignments a
                JOIN drivers d ON d.id = a.driver_id WHERE d.simulated AND a.status = 'ACTIVE'
                """).query(Active.class).list();
    }

    record Driver(UUID driverId, double latitude, double longitude, boolean available) {}

    @GetMapping("/internal/v1/simulated-drivers")
    List<Driver> drivers() {
        return jdbc.sql("""
                SELECT d.id, l.latitude, l.longitude, d.available
                FROM drivers d JOIN driver_locations l ON l.driver_id = d.id
                WHERE d.simulated
                ORDER BY d.id
                """).query((rs, row) -> new Driver(rs.getObject("id", UUID.class),
                rs.getDouble("latitude"), rs.getDouble("longitude"), rs.getBoolean("available"))).list();
    }
}
