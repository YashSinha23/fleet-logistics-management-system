package com.logisticfleet.fleetassignmentservice.events;

import com.logisticfleet.events.FleetEvents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FleetOutboxPublisherTests {

    private static final FleetOutboxRepository.PendingEvent EVENT =
            new FleetOutboxRepository.PendingEvent(UUID.randomUUID(), UUID.randomUUID(),
                    FleetEvents.FLEET_TOPIC, "{\"eventType\":\"DriverAssigned\"}");

    @Mock private FleetOutboxRepository outbox;
    @Mock private KafkaTemplate<String, String> kafka;
    @InjectMocks private FleetOutboxPublisher publisher;

    @Test
    void publishesTheStoredPayloadUsingTheOrderKey() {
        when(outbox.tryAcquirePublisherLock()).thenReturn(true);
        when(outbox.findNextPending()).thenReturn(Optional.of(EVENT));
        when(kafka.send(EVENT.topic(), EVENT.orderId().toString(), EVENT.payload()))
                .thenReturn(CompletableFuture.completedFuture(null));

        publisher.publishNext();

        var operations = inOrder(kafka, outbox);
        operations.verify(kafka).send(EVENT.topic(), EVENT.orderId().toString(), EVENT.payload());
        operations.verify(outbox).markPublished(EVENT.eventId());
    }

    @Test
    void retriesTheSameEventAfterAnAcknowledgementFailure() {
        when(outbox.tryAcquirePublisherLock()).thenReturn(true);
        when(outbox.findNextPending()).thenReturn(Optional.of(EVENT));
        when(kafka.send(EVENT.topic(), EVENT.orderId().toString(), EVENT.payload()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("Broker unavailable")))
                .thenReturn(CompletableFuture.completedFuture(null));

        assertThrows(IllegalStateException.class, publisher::publishNext);
        verify(outbox, never()).markPublished(EVENT.eventId());

        publisher.publishNext();

        verify(kafka, times(2)).send(EVENT.topic(), EVENT.orderId().toString(), EVENT.payload());
        verify(outbox).markPublished(EVENT.eventId());
    }
}
