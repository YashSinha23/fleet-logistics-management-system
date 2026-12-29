package com.logisticfleet.orderservice.eta;

/** Initial time from booking confirmation to delivery, before a driver is known. */
public record DeliveryEta(int minimumSeconds, int maximumSeconds) {
    public DeliveryEta {
        if (minimumSeconds <= 0 || maximumSeconds < minimumSeconds) {
            throw new IllegalArgumentException("Invalid delivery time range");
        }
    }

    public static DeliveryEta estimate(double durationSeconds, EtaProperties timing) {
        if (!Double.isFinite(durationSeconds) || durationSeconds <= 0 || durationSeconds > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("A positive, representable OSRM duration is required");
        }
        // The allowances are whole seconds. Round the road leg before adding them.
        int drive = (int) Math.ceil(durationSeconds);
        return new DeliveryEta(Math.addExact(drive, timing.minimumAllowance()),
                Math.addExact(drive, timing.maximumAllowance()));
    }

    public int minimumMinutes() {
        return Math.ceilDiv(minimumSeconds, 60);
    }

    public int maximumMinutes() {
        return Math.ceilDiv(maximumSeconds, 60);
    }
}
