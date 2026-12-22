package com.logisticfleet.fleetassignmentservice.events;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.listener.CommonContainerStoppingErrorHandler;
import org.springframework.kafka.listener.CommonErrorHandler;

@Configuration(proxyBeanMethods = false)
@Profile("fleet-order-consumer")
class OrderConsumerConfiguration {

    @Bean
    CommonErrorHandler orderConsumerErrorHandler() {
        // Keep the failed offset available for replay until the retry and dead-letter handling arrives.
        return new CommonContainerStoppingErrorHandler();
    }
}
