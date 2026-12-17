package com.logisticfleet.fleetassignmentservice.assignment;

import java.time.OffsetDateTime;
import java.util.UUID;

public record Assignment(
        UUID id,
        UUID orderId,
        UUID driverId,
        String status,
        double distanceKm,
        double driverStartLatitude,
        double driverStartLongitude,
        OffsetDateTime assignedAt,
        OffsetDateTime endedAt
) {
}