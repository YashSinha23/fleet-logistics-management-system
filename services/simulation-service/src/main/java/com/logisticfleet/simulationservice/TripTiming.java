package com.logisticfleet.simulationservice;

import com.logisticfleet.events.FleetEvents.SimulatedTrip;

import java.util.SplittableRandom;
import java.util.UUID;

// The random draws depend on the assignment, never on the OSRM estimate.
record TripTiming(int waitSeconds, int pickupDelaySeconds, int deliveryDelaySeconds) {
    static TripTiming forAssignment(UUID assignmentId, OsrmClient.Plan plan) {
        var random = new SplittableRandom(assignmentId.getMostSignificantBits()
                ^ Long.rotateLeft(assignmentId.getLeastSignificantBits(), 23));
        int wait = random.nextInt(30, 91);
        int pickupDelay = random.nextInt(61);
        int deliveryDelay = random.nextInt(91);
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
