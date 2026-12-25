package com.logisticfleet.orderservice.events;

import com.logisticfleet.events.FleetEvents;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.core.JacksonException;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@Profile("order-assignment-consumer")
class OrderAssignmentConsumerConfiguration {

    private static final Logger log = LoggerFactory.getLogger(OrderAssignmentConsumerConfiguration.class);

    @Bean
    DefaultErrorHandler orderAssignmentConsumerErrorHandler(KafkaTemplate<String, String> kafka) {
        var recoverer = new DeadLetterPublishingRecoverer(kafka, (record, failure) ->
                new TopicPartition(FleetEvents.TRACKING_TOPIC.equals(record.topic())
                        ? "tracking.events.v1.order.dlt" : FleetEvents.ORDER_ASSIGNMENT_DLT, record.partition()));
        recoverer.setVerifyPartition(false);
        recoverer.setFailIfSendResultIsError(true);
        recoverer.setWaitForSendResultTimeout(Duration.ofSeconds(15));

        var handler = new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, 2L));
        handler.addNotRetryableExceptions(IllegalArgumentException.class, JacksonException.class);
        handler.setSeekAfterError(false);
        handler.setResetStateOnExceptionChange(false);
        handler.setRetryListeners((record, failure, attempt) ->
                log.warn("Kafka delivery attempt {} failed at {}-{} offset {}: {}",
                        attempt, record.topic(), record.partition(), record.offset(), failure.getMessage()));
        return handler;
    }
}
