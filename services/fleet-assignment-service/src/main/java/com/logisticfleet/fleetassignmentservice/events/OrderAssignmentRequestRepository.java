package com.logisticfleet.fleetassignmentservice.events;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class OrderAssignmentRequestRepository {

    private final JdbcClient jdbc;

    OrderAssignmentRequestRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    boolean insert(UUID orderId, UUID eventId, String payload) {
        return jdbc.sql("""
                INSERT INTO order_assignment_requests (order_id, event_id, payload)
                VALUES (:orderId, :eventId, CAST(:payload AS jsonb))
                ON CONFLICT (order_id) DO NOTHING
                """)
                .param("orderId", orderId)
                .param("eventId", eventId)
                .param("payload", payload)
                .update() == 1;
    }

    void recordAssignment(UUID orderId, UUID assignmentId) {
        jdbc.sql("""
                UPDATE order_assignment_requests
                SET assignment_id = :assignmentId
                WHERE order_id = :orderId
                """)
                .param("orderId", orderId)
                .param("assignmentId", assignmentId)
                .update();
    }

    List<UUID> findDueOrders(int limit) {
        return jdbc.sql("""
                SELECT r.order_id
                FROM order_assignment_requests r
                WHERE r.assignment_id IS NULL
                  AND r.next_attempt_at <= CURRENT_TIMESTAMP
                  AND NOT EXISTS (
                      SELECT 1 FROM cancelled_orders c WHERE c.order_id = r.order_id
                  )
                ORDER BY r.next_attempt_at, r.order_id
                LIMIT :limit
                """)
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    Optional<String> findDuePayload(UUID orderId) {
        return jdbc.sql("""
                SELECT CAST(payload AS text)
                FROM order_assignment_requests
                WHERE order_id = :orderId AND assignment_id IS NULL
                  AND next_attempt_at <= clock_timestamp()
                """)
                .param("orderId", orderId)
                .query(String.class)
                .optional();
    }

    void defer(UUID orderId) {
        jdbc.sql("""
                UPDATE order_assignment_requests
                SET next_attempt_at = clock_timestamp() + INTERVAL '30 seconds'
                WHERE order_id = :orderId AND assignment_id IS NULL
                """)
                .param("orderId", orderId)
                .update();
    }
}
