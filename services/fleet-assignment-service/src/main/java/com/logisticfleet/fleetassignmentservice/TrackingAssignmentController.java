package com.logisticfleet.fleetassignmentservice;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.UUID;
import java.util.List;
import java.time.OffsetDateTime;

@RestController
class TrackingAssignmentController {
    private final JdbcClient db;

    TrackingAssignmentController(JdbcClient db) {
        this.db = db;
    }

    record State(UUID orderId, UUID driverId, String status, java.time.OffsetDateTime assignedAt) {}

    record ActiveAssignment(UUID assignmentId, UUID orderId, UUID driverId, OffsetDateTime assignedAt) {}

    @GetMapping("/internal/v1/assignments/active-simulated")
    List<ActiveAssignment> activeSimulated() {
        return db.sql("""
                SELECT a.id AS assignment_id, a.order_id, a.driver_id, a.assigned_at
                FROM assignments a JOIN drivers d ON d.id = a.driver_id
                WHERE a.status = 'ACTIVE' AND d.simulated
                """).query(ActiveAssignment.class).list();
    }

    @GetMapping("/internal/v1/assignments/{id}")
    State read(@PathVariable UUID id) {
        return db.sql("""
                SELECT order_id, driver_id, status, assigned_at
                FROM assignments WHERE id = ?
                """).param(id).query(State.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
