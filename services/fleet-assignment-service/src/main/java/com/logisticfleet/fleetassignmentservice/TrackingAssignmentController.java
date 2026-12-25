package com.logisticfleet.fleetassignmentservice;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.UUID;

@RestController
class TrackingAssignmentController {
    private final JdbcClient db;

    TrackingAssignmentController(JdbcClient db) {
        this.db = db;
    }

    record State(UUID orderId, UUID driverId, String status, java.time.OffsetDateTime assignedAt) {}

    @GetMapping("/internal/v1/assignments/{id}")
    State read(@PathVariable UUID id) {
        return db.sql("""
                SELECT order_id, driver_id, status, assigned_at
                FROM assignments WHERE id = ?
                """).param(id).query(State.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
