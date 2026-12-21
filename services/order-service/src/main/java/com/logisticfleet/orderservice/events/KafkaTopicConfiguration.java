package com.logisticfleet.orderservice.events;

import com.logisticfleet.events.FleetEvents;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.config.TopicBuilder;

@Configuration(proxyBeanMethods = false)
@Profile("kafka-topics")
class KafkaTopicConfiguration {

    @Bean
    NewTopic ordersEventsTopic() {
        return TopicBuilder.name(FleetEvents.ORDERS_TOPIC)
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    NewTopic fleetEventsTopic() {
        return TopicBuilder.name(FleetEvents.FLEET_TOPIC)
                .partitions(3)
                .replicas(1)
                .build();
    }
}