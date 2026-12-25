package com.logisticfleet.trackingservice;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/inbox")
class InboxController {
    private final JdbcClient db;

    InboxController(JdbcClient db) {
        this.db = db;
    }

    record Notification(UUID id, UUID orderId, String type, String message, OffsetDateTime createdAt) {}
    record Alert(long id, UUID orderId, UUID assignmentId, UUID driverId, String type, String message,
                 OffsetDateTime openedAt, OffsetDateTime resolvedAt) {}

    @GetMapping("/notifications")
    ResponseEntity<List<Notification>> notifications(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        UUID customer;
        try {
            customer = UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException failure) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        long offset = offset(page, size);
        var rows = db.sql("""
                SELECT id, order_id, type, created_at,
                       CASE type WHEN 'PARCEL_PICKED_UP' THEN 'Parcel picked up.'
                                 ELSE 'Parcel delivered.' END AS message
                FROM customer_notifications WHERE customer_id = :customer
                ORDER BY created_at DESC, id DESC LIMIT :size OFFSET :offset
                """).param("customer", customer).param("size", size).param("offset", offset)
                .query(Notification.class).list();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(rows);
    }

    @GetMapping("/alerts")
    ResponseEntity<List<Alert>> alerts(@RequestParam(defaultValue = "false") boolean includeResolved,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        long offset = offset(page, size);
        var rows = db.sql("""
                SELECT id, order_id, assignment_id, driver_id, opened_at, resolved_at,
                       'STALE_POSITION' AS type, 'Tracking updates delayed.' AS message
                FROM dispatcher_alerts WHERE :includeResolved OR resolved_at IS NULL
                ORDER BY opened_at DESC, id DESC LIMIT :size OFFSET :offset
                """).param("includeResolved", includeResolved).param("size", size).param("offset", offset)
                .query(Alert.class).list();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(rows);
    }

    private static long offset(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use page >= 0 and size between 1 and 100");
        }
        return (long) page * size;
    }
}
