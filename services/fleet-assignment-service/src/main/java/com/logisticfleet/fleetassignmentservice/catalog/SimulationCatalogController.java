package com.logisticfleet.fleetassignmentservice.catalog;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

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

    // The UPDATE competes for the same driver row as assignment. A repeated request
    // cannot extend an ongoing break, and expiry needs no worker to release the driver.
    @PostMapping("/internal/v1/simulated-drivers/{id}/break")
    boolean startBreak(@PathVariable UUID id) {
        return jdbc.sql("""
                UPDATE drivers d SET break_until = statement_timestamp() + interval '60 seconds'
                WHERE d.id = :id AND d.simulated AND d.available
                  AND d.break_until <= statement_timestamp()
                  AND NOT EXISTS (SELECT 1 FROM assignments a
                                  WHERE a.driver_id = d.id AND a.status = 'ACTIVE')
                """).param("id", id).update() == 1;
    }

    record Driver(UUID driverId, double latitude, double longitude, boolean available, boolean onBreak) {}

    @GetMapping("/internal/v1/simulated-drivers")
    List<Driver> drivers() {
        return jdbc.sql("""
                SELECT d.id, l.latitude, l.longitude,
                       d.available AND d.break_until <= statement_timestamp() AS available,
                       d.break_until > statement_timestamp() AS on_break
                FROM drivers d JOIN driver_locations l ON l.driver_id = d.id
                WHERE d.simulated
                ORDER BY d.id
                """).query((rs, row) -> new Driver(rs.getObject("id", UUID.class),
                rs.getDouble("latitude"), rs.getDouble("longitude"), rs.getBoolean("available"), rs.getBoolean("on_break"))).list();
    }
}
