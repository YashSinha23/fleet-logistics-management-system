package com.logisticfleet.orderservice.events;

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
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.support.SendResult;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderAssignmentConsumerRecoveryTests {

    @Mock private KafkaTemplate<String, String> kafka;
    @Mock private Consumer<String, String> consumer;
    @Mock private MessageListenerContainer container;

    @Test
    void malformedAssignmentGoesToTheOrderConsumersDeadLetterTopic() {
        var handler = new OrderAssignmentConsumerConfiguration().orderAssignmentConsumerErrorHandler(kafka);
        var record = new ConsumerRecord<>(FleetEvents.FLEET_TOPIC, 2, 12, "order-key", "{broken");
        var failure = assertThrows(JacksonException.class,
                () -> JsonMapper.builder().build().readTree(record.value()));
        when(kafka.send(ArgumentMatchers.<ProducerRecord<String, String>>any()))
                .thenAnswer(call -> CompletableFuture.completedFuture(
                        new SendResult<>(call.getArgument(0), mock(RecordMetadata.class))));

        assertTrue(handler.handleOne(failure, record, consumer, container));
        verify(kafka).send(argThat((ProducerRecord<String, String> deadLetter) ->
                FleetEvents.ORDER_ASSIGNMENT_DLT.equals(deadLetter.topic())
                        && deadLetter.partition() == record.partition()
                        && record.key().equals(deadLetter.key())
                        && record.value().equals(deadLetter.value())));
    }
}
