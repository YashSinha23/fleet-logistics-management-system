package com.logisticfleet.trackingservice;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
@EnableScheduling
@Profile("trip-workers")
class TrackingPublisher {
    private final JdbcClient db;
    private final KafkaTemplate<String, String> kafka;

    TrackingPublisher(JdbcClient db, KafkaTemplate<String, String> kafka) {
        this.db = db;
        this.kafka = kafka;
    }

    record Pending(UUID eventId, String topic, UUID eventKey, String payload) {}

    @Scheduled(fixedDelay = 250)
    @Transactional(rollbackFor = Exception.class)
    public void publish() throws Exception {
        var batch = db.sql("""
                SELECT event_id, topic, event_key, payload::text AS payload FROM tracking_outbox
                WHERE published_at IS NULL ORDER BY created_at, event_id LIMIT 100 FOR UPDATE
                """).query(Pending.class).list();
        var sends = batch.stream().map(row -> kafka.send(row.topic(), row.eventKey().toString(), row.payload())).toList();
        for (var send : sends) send.get(10, TimeUnit.SECONDS);
        for (var row : batch) {
            db.sql("UPDATE tracking_outbox SET published_at = clock_timestamp() WHERE event_id = ?")
                    .param(row.eventId()).update();
        }
    }

    @Scheduled(fixedDelay = 3600000)
    public void expireReports() {
        db.sql("DELETE FROM driver_location_reports WHERE accepted_at < now() - interval '7 days'").update();
    }
}
