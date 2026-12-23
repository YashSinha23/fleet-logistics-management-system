package com.logisticfleet.fleetassignmentservice.events;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Service
public class FleetOutboxPublisher {

    private final FleetOutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;

    public FleetOutboxPublisher(
            FleetOutboxRepository outbox,
            KafkaTemplate<String, String> kafka
    ) {
        this.outbox = outbox;
        this.kafka = kafka;
    }

    @Transactional
    public void publishNext() {
        if (!outbox.tryAcquirePublisherLock()) {
            return;
        }

        var pending = outbox.findNextPending();
        if (pending.isEmpty()) {
            return;
        }

        var event = pending.get();
        try {
            kafka.send(event.topic(), event.orderId().toString(), event.payload())
                    .get(12, TimeUnit.SECONDS);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing " + event.eventId(), failure);
        } catch (ExecutionException | TimeoutException failure) {
            throw new IllegalStateException(
                    "Kafka did not confirm event " + event.eventId() + ": " + failure.getMessage(),
                    failure);
        }

        outbox.markPublished(event.eventId());
    }
}
