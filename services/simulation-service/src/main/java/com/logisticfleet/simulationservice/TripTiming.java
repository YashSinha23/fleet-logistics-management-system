package com.logisticfleet.simulationservice;

import com.logisticfleet.events.FleetEvents.SimulatedTrip;

import java.util.SplittableRandom;
import java.util.UUID;

// The random draws depend on the assignment and configured seed, never on the OSRM estimate.
record TripTiming(int waitSeconds, int pickupDelaySeconds, int deliveryDelaySeconds) {
    static TripTiming forAssignment(UUID assignmentId, OsrmClient.Plan plan, SimulationRules rules) {
        var random = new SplittableRandom(assignmentId.getMostSignificantBits()
                ^ Long.rotateLeft(assignmentId.getLeastSignificantBits(), 23) ^ rules.seed());
        int wait = random.nextInt(rules.minWaitSeconds(), rules.maxWaitSeconds() + 1);
        int pickupDelay = random.nextInt(rules.maxPickupDelaySeconds() + 1);
        int deliveryDelay = random.nextInt(rules.maxDeliveryDelaySeconds() + 1);
        return new TripTiming(wait,
                plan.toPickup().durationSeconds() == 0 ? 0 : pickupDelay,
                plan.toDelivery().durationSeconds() == 0 ? 0 : deliveryDelay);
    }

    SimulatedTrip measurements(UUID tripId, OsrmClient.Plan plan, double elapsedSeconds) {
        return new SimulatedTrip(tripId, plan.toPickup().distanceMeters() + plan.toDelivery().distanceMeters(),
                plan.toPickup().durationSeconds() + plan.toDelivery().durationSeconds(),
                elapsedSeconds, waitSeconds, pickupDelaySeconds, deliveryDelaySeconds);
    }
}
