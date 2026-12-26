package com.logisticfleet.simulationservice;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.concurrent.TimeUnit;

// Only movement, pickup waits and trip measurements use the delivery clock.
@ConfigurationProperties("simulation")
record SimulationRules(int tickSeconds, int idleHeartbeatSeconds, double deliverySpeed,
                       long seed, int minWaitSeconds, int maxWaitSeconds,
                       int maxPickupDelaySeconds, int maxDeliveryDelaySeconds) {
    SimulationRules {
        if (tickSeconds < 1 || tickSeconds >= 30)
            throw new IllegalArgumentException("simulation.tick-seconds must be 1..29 for Tracking's 30s alert");
        // Heartbeats run on ticks. Allow for rounding up to the next tick.
        if (idleHeartbeatSeconds < 1 || idleHeartbeatSeconds > 89
                || Math.ceilDiv(idleHeartbeatSeconds, tickSeconds) * tickSeconds >= 90)
            throw new IllegalArgumentException("simulation.idle-heartbeat-seconds must fire before Fleet's 90s cutoff");
        if (!Double.isFinite(deliverySpeed) || deliverySpeed < 1 || deliverySpeed > 100)
            throw new IllegalArgumentException("simulation.delivery-speed must be between 1 and 100");
        if (minWaitSeconds < 0 || maxWaitSeconds < minWaitSeconds || maxWaitSeconds == Integer.MAX_VALUE)
            throw new IllegalArgumentException("Invalid simulation.min-wait-seconds / max-wait-seconds range");
        if (maxPickupDelaySeconds < 0 || maxDeliveryDelaySeconds < 0
                || maxPickupDelaySeconds == Integer.MAX_VALUE || maxDeliveryDelaySeconds == Integer.MAX_VALUE)
            throw new IllegalArgumentException("Invalid simulation pickup or delivery delay limit");
    }

    double deliverySeconds(long elapsedNanos) {
        return elapsedNanos / 1e9 * deliverySpeed;
    }

    long realWaitNanos(int simulatedSeconds) {
        return (long) Math.ceil(TimeUnit.SECONDS.toNanos(simulatedSeconds) / deliverySpeed);
    }
}
