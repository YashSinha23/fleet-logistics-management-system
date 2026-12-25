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
        return localTopic(FleetEvents.ORDERS_TOPIC);
    }

    @Bean
    NewTopic fleetEventsTopic() {
        return localTopic(FleetEvents.FLEET_TOPIC);
    }

    @Bean
    NewTopic fleetAssignmentDeadLetterTopic() {
        return localTopic(FleetEvents.FLEET_ASSIGNMENT_DLT);
    }

    @Bean
    NewTopic orderAssignmentDeadLetterTopic() {
        return localTopic(FleetEvents.ORDER_ASSIGNMENT_DLT);
    }

    @Bean
    NewTopic simulationEventsTopic() {
        return localTopic(FleetEvents.SIMULATION_TOPIC);
    }

    @Bean
    NewTopic trackingEventsTopic() {
        return localTopic(FleetEvents.TRACKING_TOPIC);
    }

    @Bean
    NewTopic simulationDeadLetters() {
        return localTopic("simulation.events.v1.tracking.dlt");
    }

    @Bean
    NewTopic tripAssignmentDeadLetters() {
        return localTopic("fleet.events.v1.simulation.dlt");
    }

    @Bean
    NewTopic tripOrderDeadLetters() {
        return localTopic("tracking.events.v1.order.dlt");
    }

    @Bean
    NewTopic tripFleetDeadLetters() {
        return localTopic("tracking.events.v1.fleet.dlt");
    }

    private static NewTopic localTopic(String name) {
        return TopicBuilder.name(name)
                .partitions(3)
                .replicas(1)
                .build();
    }
}
