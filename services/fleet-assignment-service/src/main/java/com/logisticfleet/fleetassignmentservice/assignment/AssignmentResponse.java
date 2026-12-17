package com.logisticfleet.fleetassignmentservice.assignment;

import java.util.UUID;

public record AssignmentResponse(
        UUID orderId,
        Outcome outcome,
        Assignment assignment
) {

    public enum Outcome {
        ASSIGNED,
        NO_DRIVER_AVAILABLE
    }

    public static AssignmentResponse assigned(
            Assignment assignment
    ) {
        return new AssignmentResponse(
                assignment.orderId(),
                Outcome.ASSIGNED,
                assignment
        );
    }

    public static AssignmentResponse noDriverAvailable(
            UUID orderId
    ) {
        return new AssignmentResponse(
                orderId,
                Outcome.NO_DRIVER_AVAILABLE,
                null
        );
    }
}