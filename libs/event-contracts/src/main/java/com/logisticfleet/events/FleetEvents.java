package com.logisticfleet.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class FleetEvents {

    public static final String ORDERS_TOPIC = "orders.events.v1";
    public static final String FLEET_TOPIC = "fleet.events.v1";
    public static final String FLEET_ASSIGNMENT_DLT = "orders.events.v1.fleet-assignment.dlt";
    public static final String ORDER_ASSIGNMENT_DLT = "fleet.events.v1.order-assignment.dlt";

    public static final int V1 = 1;
    public static final String ORDER_CREATED = "OrderCreated";
    public static final String ORDER_CANCELLED = "OrderCancelled";
    public static final String DRIVER_ASSIGNED = "DriverAssigned";

    public static final String SIMULATION_TOPIC = "simulation.events.v1";
    public static final String TRACKING_TOPIC = "tracking.events.v1";
    public static final String DRIVER_LOCATION_REPORTED = "DriverLocationReported";
    public static final String DRIVER_LOCATION_UPDATED = "DriverLocationUpdated";
    public static final String PICKUP_REACHED = "PickupReached";
    public static final String DELIVERY_REACHED = "DeliveryReached";
    public static final String DELIVERY_STARTED = "DeliveryStarted";
    public static final String DELIVERY_COMPLETED = "DeliveryCompleted";

    private FleetEvents() {
    }

    public record Coordinates(BigDecimal latitude, BigDecimal longitude) {
    }

    public record OrderCreated(
            UUID eventId,
            String eventType,
            int schemaVersion,
            Instant occurredAt,
            UUID orderId,
            Coordinates pickup,
            Coordinates delivery
    ) {
    }

    public record OrderCancelled(
            UUID eventId,
            String eventType,
            int schemaVersion,
            Instant occurredAt,
            UUID orderId,
            Instant cancelledAt
    ) {
    }

    public record DriverAssigned(
            UUID eventId,
            String eventType,
            int schemaVersion,
            Instant occurredAt,
            UUID orderId,
            UUID assignmentId,
            UUID driverId,
            Coordinates driverStart,
            Coordinates pickup,
            Coordinates delivery,
            BigDecimal straightLineDistanceMeters
    ) {
    }

    public record DriverLocationReported(
            UUID eventId, String eventType, int schemaVersion, Instant occurredAt,
            UUID driverId, BigDecimal latitude, BigDecimal longitude, Instant recordedAt
    ) {
    }

    public record DriverLocationUpdated(
            UUID eventId, String eventType, int schemaVersion, Instant occurredAt,
            UUID driverId, BigDecimal latitude, BigDecimal longitude, Instant recordedAt
    ) {
    }

    public record PickupReached(
            UUID eventId, String eventType, int schemaVersion, Instant occurredAt,
            UUID orderId, UUID assignmentId, UUID driverId, Instant reachedAt,
            BigDecimal latitude, BigDecimal longitude
    ) {
    }

    public record DeliveryReached(
            UUID eventId, String eventType, int schemaVersion, Instant occurredAt,
            UUID orderId, UUID assignmentId, UUID driverId, Instant reachedAt,
            BigDecimal latitude, BigDecimal longitude
    ) {
    }

    public record DeliveryStarted(
            UUID eventId, String eventType, int schemaVersion, Instant occurredAt,
            UUID orderId, UUID assignmentId, UUID driverId, Instant acceptedAt
    ) {
    }

    public record DeliveryCompleted(
            UUID eventId, String eventType, int schemaVersion, Instant occurredAt,
            UUID orderId, UUID assignmentId, UUID driverId, Instant acceptedAt
    ) {
    }
}
