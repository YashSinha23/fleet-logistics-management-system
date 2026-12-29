package com.logisticfleet.orderservice.eta;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** All allowances are normal delivery seconds, independent of simulation acceleration. */
@ConfigurationProperties("fleet.eta")
public record EtaProperties(int assignmentMaxSeconds, int pickupTravelMinSeconds, int pickupTravelMaxSeconds,
                            int pickupWaitMinSeconds, int pickupWaitMaxSeconds,
                            int pickupDelayMaxSeconds, int deliveryDelayMaxSeconds) {
    public EtaProperties {
        if (assignmentMaxSeconds < 0 || pickupTravelMinSeconds < 0 || pickupWaitMinSeconds < 0
                || pickupTravelMaxSeconds < pickupTravelMinSeconds || pickupWaitMaxSeconds < pickupWaitMinSeconds
                || pickupDelayMaxSeconds < 0 || deliveryDelayMaxSeconds < 0) {
            throw new IllegalArgumentException("ETA allowances must be nonnegative with ordered ranges");
        }
        long upper = (long) assignmentMaxSeconds + pickupTravelMaxSeconds + pickupWaitMaxSeconds
                + pickupDelayMaxSeconds + deliveryDelayMaxSeconds;
        if (upper >= Integer.MAX_VALUE) {
            throw new IllegalArgumentException("ETA allowances leave no room for driving time");
        }
    }

    int minimumAllowance() {
        return pickupTravelMinSeconds + pickupWaitMinSeconds;
    }

    int maximumAllowance() {
        return assignmentMaxSeconds + pickupTravelMaxSeconds + pickupWaitMaxSeconds
                + pickupDelayMaxSeconds + deliveryDelayMaxSeconds;
    }
}
