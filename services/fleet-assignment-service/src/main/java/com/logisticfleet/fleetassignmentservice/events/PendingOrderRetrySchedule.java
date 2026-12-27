package com.logisticfleet.fleetassignmentservice.events;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.UUID;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@Profile({"fleet-order-consumer", "fleet-pending-order-retry"})
class PendingOrderRetrySchedule {

    private static final Logger log = LoggerFactory.getLogger(PendingOrderRetrySchedule.class);
    private static final int BATCH_SIZE = 20;

    private final OrderAssignmentRequestRepository requests;
    private final OrderCreatedHandler handler;

    PendingOrderRetrySchedule(OrderAssignmentRequestRepository requests, OrderCreatedHandler handler) {
        this.requests = requests;
        this.handler = handler;
    }

    @Scheduled(fixedDelay = 250)
    public void retryDueOrders() {
        for (UUID orderId : requests.findDueOrders(BATCH_SIZE)) {
            try {
                handler.retryPending(orderId);
            } catch (RuntimeException failure) {
                log.warn("Could not retry pending order {}. It remains queued.", orderId, failure);
            }
        }
    }
}
