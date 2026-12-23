package com.logisticfleet.fleetassignmentservice.events;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class FleetOutboxRepository {

    private final JdbcClient jdbc;

    public FleetOutboxRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void append(UUID eventId, UUID orderId, UUID assignmentId, String topic, String payload) {
        jdbc.sql("""
                INSERT INTO fleet_outbox (event_id, order_id, assignment_id, topic, payload)
                VALUES (:eventId, :orderId, :assignmentId, :topic, CAST(:payload AS jsonb))
                """)
                .param("eventId", eventId)
                .param("orderId", orderId)
                .param("assignmentId", assignmentId)
                .param("topic", topic)
                .param("payload", payload)
                .update();
    }

    public boolean tryAcquirePublisherLock() {
        return jdbc.sql("""
            SELECT pg_try_advisory_xact_lock(hashtext('fleet-outbox-publisher'), 1)
            """)
                .query(Boolean.class)
                .single();
    }

    public Optional<PendingEvent> findNextPending() {
        return jdbc.sql("""
            SELECT event_id, order_id, topic, CAST(payload AS text) AS payload
            FROM fleet_outbox
            WHERE published_at IS NULL
            ORDER BY created_at, event_id
            LIMIT 1
            """)
                .query((rs, rowNum) -> new PendingEvent(
                        rs.getObject("event_id", UUID.class),
                        rs.getObject("order_id", UUID.class),
                        rs.getString("topic"),
                        rs.getString("payload")))
                .optional();
    }

    public void markPublished(UUID eventId) {
        int updated = jdbc.sql("""
            UPDATE fleet_outbox
            SET published_at = clock_timestamp()
            WHERE event_id = :eventId AND published_at IS NULL
            """)
                .param("eventId", eventId)
                .update();

        if (updated != 1) {
            throw new IllegalStateException("Expected one pending outbox row for " + eventId);
        }
    }

    public record PendingEvent(UUID eventId, UUID orderId, String topic, String payload) {
    }
}
