package com.logisticfleet.orderservice.events;

import com.logisticfleet.events.FleetEvents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderOutboxPublisherTests {

    private static final OrderOutboxRepository.PendingEvent EVENT =
            new OrderOutboxRepository.PendingEvent(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    FleetEvents.ORDERS_TOPIC,
                    "{\"eventType\":\"OrderCreated\"}"
            );

    @Mock
    private OrderOutboxRepository outbox;

    @Mock
    private KafkaTemplate<String, String> kafka;

    @InjectMocks
    private OrderOutboxPublisher publisher;

    @Test
    void sendsStoredPayloadWithOrderKeyAndMarksTheEventPublished() {
        when(outbox.tryAcquirePublisherLock()).thenReturn(true);
        when(outbox.findNextPending()).thenReturn(Optional.of(EVENT));
        when(kafka.send(EVENT.topic(), EVENT.orderId().toString(), EVENT.payload()))
                .thenReturn(CompletableFuture.completedFuture(null));

        publisher.publishNext();

        InOrder sequence = inOrder(kafka, outbox);
        sequence.verify(kafka).send(EVENT.topic(), EVENT.orderId().toString(), EVENT.payload());
        sequence.verify(outbox).markPublished(EVENT.eventId());
    }

    @Test
    void keepsFailedEventPendingAndRetriesTheSamePayload() {
        when(outbox.tryAcquirePublisherLock()).thenReturn(true);
        when(outbox.findNextPending()).thenReturn(Optional.of(EVENT));
        when(kafka.send(EVENT.topic(), EVENT.orderId().toString(), EVENT.payload()))
                .thenReturn(CompletableFuture.failedFuture(
                        new IllegalStateException("Broker unavailable")))
                .thenReturn(CompletableFuture.completedFuture(null));

        assertThrows(IllegalStateException.class, publisher::publishNext);
        verify(outbox, never()).markPublished(EVENT.eventId());

        publisher.publishNext();

        verify(kafka, times(2)).send(EVENT.topic(), EVENT.orderId().toString(), EVENT.payload());
        verify(outbox).markPublished(EVENT.eventId());
    }

    @Test
    void skipsPollingWhenAnotherPublisherHoldsTheLock() {
        when(outbox.tryAcquirePublisherLock()).thenReturn(false);

        publisher.publishNext();

        verify(outbox, never()).findNextPending();
        verifyNoInteractions(kafka);
    }

    @Test
    void sendsNothingWhenTheOutboxHasNoPendingEvents() {
        when(outbox.tryAcquirePublisherLock()).thenReturn(true);
        when(outbox.findNextPending()).thenReturn(Optional.empty());

        publisher.publishNext();

        verifyNoInteractions(kafka);
    }
}