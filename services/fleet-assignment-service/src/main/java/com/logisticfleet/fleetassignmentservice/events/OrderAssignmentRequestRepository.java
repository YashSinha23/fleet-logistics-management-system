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

    void insert(UUID orderId, UUID eventId, String payload) {
        jdbc.sql("""
                WITH search AS (
                    SELECT statement_timestamp() AS started,
                           statement_timestamp() + (5 + floor(random() * 11)) * INTERVAL '1 second' AS deadline
                )
                INSERT INTO order_assignment_requests
                    (order_id, event_id, payload, received_at, search_deadline_at, next_attempt_at)
                SELECT :orderId, :eventId, CAST(:payload AS jsonb), started, deadline, deadline FROM search
                ON CONFLICT (order_id) DO NOTHING
                """)
                .param("orderId", orderId)
                .param("eventId", eventId)
                .param("payload", payload)
                .update();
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
