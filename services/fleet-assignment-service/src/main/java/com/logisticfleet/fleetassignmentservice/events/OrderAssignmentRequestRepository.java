package com.logisticfleet.fleetassignmentservice.events;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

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
}
