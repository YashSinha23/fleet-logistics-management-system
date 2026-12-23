package com.logisticfleet.fleetassignmentservice.events;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@Profile("fleet-outbox-publisher")
class FleetOutboxSchedule {

    private static final Logger log = LoggerFactory.getLogger(FleetOutboxSchedule.class);

    private final FleetOutboxPublisher publisher;

    FleetOutboxSchedule(FleetOutboxPublisher publisher) {
        this.publisher = publisher;
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-delay-ms:1000}")
    public void poll() {
        try {
            publisher.publishNext();
        } catch (RuntimeException failure) {
            log.warn("Fleet outbox poll failed. Will retry on the next poll. {}",
                    failure.getMessage());
        }
    }
}
