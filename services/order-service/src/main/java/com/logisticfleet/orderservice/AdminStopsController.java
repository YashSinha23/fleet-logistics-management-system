package com.logisticfleet.orderservice;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
class AdminStopsController {
    private final JdbcClient db;

    AdminStopsController(JdbcClient db) {
        this.db = db;
    }

    record Stop(String address, double latitude, double longitude) {}
    record Stops(Stop pickup, Stop delivery) {}

    @GetMapping("/internal/v1/admin/assignments/{id}/stops")
    ResponseEntity<Stops> stops(@PathVariable UUID id, @RequestParam UUID driverId, @RequestParam UUID orderId) {
        var result = db.sql("""
                SELECT pickup_address, pickup_latitude, pickup_longitude,
                       delivery_address, delivery_latitude, delivery_longitude
                FROM orders WHERE assignment_id = ? AND driver_id = ? AND id = ?
                  AND status IN ('ASSIGNED', 'IN_TRANSIT')
                """).param(id).param(driverId).param(orderId)
                .query((rs, row) -> new Stops(
                        new Stop(rs.getString(1), rs.getDouble(2), rs.getDouble(3)),
                        new Stop(rs.getString(4), rs.getDouble(5), rs.getDouble(6)))).optional();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result.orElse(null));
    }
}
