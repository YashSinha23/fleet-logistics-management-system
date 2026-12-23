package com.logisticfleet.fleetassignmentservice.events;

import com.logisticfleet.events.FleetEvents;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.kafka.support.SendResult;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FleetConsumerRecoveryTests {

    private static final ConsumerRecord<String, String> RECORD =
            new ConsumerRecord<>(FleetEvents.ORDERS_TOPIC, 1, 42, "order-key", "{}");

    @Mock private KafkaTemplate<String, String> kafka;
    @Mock private Consumer<String, String> consumer;
    @Mock private MessageListenerContainer container;

    @Test
    void transientFailureRetriesTwiceBeforeDeadLettering() {
        var handler = new OrderConsumerConfiguration().orderConsumerErrorHandler(kafka);
        var failure = new TransientDataAccessResourceException("Database unavailable");

        assertFalse(handler.handleOne(failure, RECORD, consumer, container));
        assertFalse(handler.handleOne(failure, RECORD, consumer, container));
        verify(kafka, never()).send(ArgumentMatchers.<ProducerRecord<String, String>>any());

        confirmPublish();
        assertTrue(handler.handleOne(failure, RECORD, consumer, container));
        verifyDeadLetter();
    }

    @Test
    void invalidEventGoesStraightToDeadLetter() {
        var handler = new OrderConsumerConfiguration().orderConsumerErrorHandler(kafka);
        confirmPublish();

        assertTrue(handler.handleOne(new IllegalArgumentException("Invalid event"),
                RECORD, consumer, container));
        verifyDeadLetter();
    }

    @Test
    void failedDeadLetterSendLeavesRecordForRedelivery() {
        var handler = new OrderConsumerConfiguration().orderConsumerErrorHandler(kafka);
        when(kafka.send(ArgumentMatchers.<ProducerRecord<String, String>>any()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("Broker unavailable")));

        assertFalse(handler.handleOne(new IllegalArgumentException("Invalid event"),
                RECORD, consumer, container));
        verifyDeadLetter();
    }

    private void confirmPublish() {
        when(kafka.send(ArgumentMatchers.<ProducerRecord<String, String>>any()))
                .thenAnswer(call -> CompletableFuture.completedFuture(
                        new SendResult<>(call.getArgument(0), mock(RecordMetadata.class))));
    }

    private void verifyDeadLetter() {
        verify(kafka).send(argThat((ProducerRecord<String, String> deadLetter) ->
                FleetEvents.FLEET_ASSIGNMENT_DLT.equals(deadLetter.topic())
                        && deadLetter.partition() == RECORD.partition()
                        && RECORD.key().equals(deadLetter.key())
                        && RECORD.value().equals(deadLetter.value())
                        && RECORD.topic().equals(new String(
                                deadLetter.headers().lastHeader(KafkaHeaders.DLT_ORIGINAL_TOPIC).value(),
                                StandardCharsets.UTF_8))));
    }
}
