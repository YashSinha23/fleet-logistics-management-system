package com.logisticfleet.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static com.logisticfleet.events.FleetEvents.*;

// Read model for the six v1 records. Location keys differ from milestone keys.
public record TripMessage(UUID eventId, String eventType, int schemaVersion, Instant occurredAt,
                          UUID driverId, UUID orderId, UUID assignmentId, BigDecimal latitude,
                          BigDecimal longitude, Instant recordedAt, Instant reachedAt, Instant acceptedAt,
                          SimulatedTrip simulatedTrip, IdleActivity idleActivity) {
    public void validate(String key, boolean raw) {
        if (eventId == null || eventType == null || schemaVersion != V1 || occurredAt == null || driverId == null)
            throw new IllegalArgumentException("Incomplete trip envelope");
        if (simulatedTrip != null && !DELIVERY_REACHED.equals(eventType))
            throw new IllegalArgumentException("Measurements require a delivery report");
        boolean location = eventType.equals(raw ? DRIVER_LOCATION_REPORTED : DRIVER_LOCATION_UPDATED);
        if (location) {
            if (recordedAt == null || !driverId.toString().equals(key))
                throw new IllegalArgumentException("Invalid driver report");
        } else {
            if (idleActivity != null) throw new IllegalArgumentException("Idle activity requires a GPS report");
            boolean milestone = raw ? PICKUP_REACHED.equals(eventType) || DELIVERY_REACHED.equals(eventType)
                    : DELIVERY_STARTED.equals(eventType) || DELIVERY_COMPLETED.equals(eventType);
            if (!milestone || assignmentId == null || orderId == null || !orderId.toString().equals(key)
                    || (raw ? reachedAt : acceptedAt) == null)
                throw new IllegalArgumentException("Invalid milestone");
        }
        if ((raw || location) && (latitude == null || longitude == null
                || latitude.abs().compareTo(BigDecimal.valueOf(90)) > 0
                || longitude.abs().compareTo(BigDecimal.valueOf(180)) > 0))
            throw new IllegalArgumentException("Invalid position");
    }
}
