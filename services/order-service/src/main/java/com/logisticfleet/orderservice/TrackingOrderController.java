package com.logisticfleet.orderservice;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.UUID;
import java.time.OffsetDateTime;

@RestController
class TrackingOrderController {
    private final JdbcClient db;

    TrackingOrderController(JdbcClient db) {
        this.db = db;
    }

    record State(String status, UUID customerId, UUID assignmentId, UUID driverId, double pickupLatitude, double pickupLongitude,
                 double deliveryLatitude, double deliveryLongitude, OffsetDateTime createdAt) {}

    @GetMapping("/internal/v1/orders/{id}")
    State read(@PathVariable UUID id) {
        return db.sql("""
                SELECT status, customer_id, assignment_id, driver_id, pickup_latitude, pickup_longitude, delivery_latitude, delivery_longitude, created_at
                FROM orders WHERE id = ?
                """).param(id).query(State.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
