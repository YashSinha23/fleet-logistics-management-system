package com.logisticfleet.orderservice.events;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class OrderOutboxRepository {

    private final JdbcClient jdbc;

    public OrderOutboxRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void append(UUID eventId, UUID orderId, String topic, String payload) {
        jdbc.sql("""
                INSERT INTO order_outbox (event_id, order_id, topic, payload)
                VALUES (:eventId, :orderId, :topic, CAST(:payload AS jsonb))
                """)
                .param("eventId", eventId)
                .param("orderId", orderId)
                .param("topic", topic)
                .param("payload", payload)
                .update();
    }
}