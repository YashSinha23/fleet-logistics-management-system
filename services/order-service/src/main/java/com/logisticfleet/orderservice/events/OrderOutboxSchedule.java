package com.logisticfleet.orderservice.events;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@Profile("order-outbox-publisher")
class OrderOutboxSchedule {

    private static final Logger log = LoggerFactory.getLogger(OrderOutboxSchedule.class);

    private final OrderOutboxPublisher publisher;

    OrderOutboxSchedule(OrderOutboxPublisher publisher) {
        this.publisher = publisher;
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-delay-ms:1000}")
    public void poll() {
        try {
            publisher.publishNext();
        } catch (RuntimeException failure) {
            log.warn("Order outbox poll failed. Will retry on the next poll. {}",
                    failure.getMessage());
        }
    }
}