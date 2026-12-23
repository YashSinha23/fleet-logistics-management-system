package com.logisticfleet.orderservice.events;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.listener.CommonContainerStoppingErrorHandler;
import org.springframework.kafka.listener.CommonErrorHandler;

@Configuration(proxyBeanMethods = false)
@Profile("order-assignment-consumer")
class OrderAssignmentConsumerConfiguration {

    @Bean
    CommonErrorHandler orderAssignmentConsumerErrorHandler() {
        return new CommonContainerStoppingErrorHandler();
    }
}
