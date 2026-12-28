package com.logisticfleet.events;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FleetEventsTests {

    private static final UUID ORDER_ID =
            UUID.fromString("3da73e10-b61c-4d78-90a1-4f118f5ca111");
    private static final Instant TIME = Instant.parse("2026-12-18T12:30:00Z");
    private static final FleetEvents.Coordinates PICKUP =
            new FleetEvents.Coordinates(new BigDecimal("40.7527"), new BigDecimal("-73.9842"));
    private static final FleetEvents.Coordinates DELIVERY =
            new FleetEvents.Coordinates(new BigDecimal("40.7484"), new BigDecimal("-73.9857"));

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void orderCreatedUsesNumericCoordinatesAndACommonEnvelope() {
        UUID eventId = UUID.randomUUID();
        var event = new FleetEvents.OrderCreated(
                eventId, FleetEvents.ORDER_CREATED, FleetEvents.V1, TIME,
                ORDER_ID, PICKUP, DELIVERY);

        JsonNode payload = roundTrip(event, "OrderCreated", eventId);

        assertTrue(payload.path("pickup").path("latitude").isNumber());
        assertTrue(payload.path("delivery").path("longitude").isNumber());
        assertFalse(payload.path("pickup").has("address"));
    }

    @Test
    void orderCancelledIncludesCancellationTime() {
        UUID eventId = UUID.randomUUID();
        var event = new FleetEvents.OrderCancelled(
                eventId, FleetEvents.ORDER_CANCELLED, FleetEvents.V1, TIME, ORDER_ID, TIME);

        JsonNode payload = roundTrip(event, "OrderCancelled", eventId);

        assertEquals(TIME.toString(), payload.path("cancelledAt").asString());
    }

    @Test
    void driverAssignedIncludesIdentifiersAndDistanceInMeters() {
        UUID eventId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID driverId = UUID.randomUUID();
        var event = new FleetEvents.DriverAssigned(
                eventId, FleetEvents.DRIVER_ASSIGNED, FleetEvents.V1, TIME,
                ORDER_ID, assignmentId, driverId, PICKUP, PICKUP, DELIVERY,
                new BigDecimal("320.5"));

        JsonNode payload = roundTrip(event, "DriverAssigned", eventId);

        assertEquals(assignmentId.toString(), payload.path("assignmentId").asString());
        assertEquals(driverId.toString(), payload.path("driverId").asString());
        assertTrue(payload.path("driverStart").path("latitude").isNumber());
        assertEquals(new BigDecimal("320.5"),
                payload.path("straightLineDistanceMeters").decimalValue());
    }

    @Test
    void simulationAndTrackingEventsRoundTrip() {
        UUID id = UUID.randomUUID();
        UUID driver = UUID.randomUUID();
        UUID assignment = UUID.randomUUID();
        var lat = PICKUP.latitude();
        var lon = PICKUP.longitude();
        roundTrip(new FleetEvents.DriverLocationReported(
                id, FleetEvents.DRIVER_LOCATION_REPORTED, 1, TIME, driver, lat, lon, TIME, FleetEvents.IdleActivity.WAITING),
                "DriverLocationReported", id);
        roundTrip(new FleetEvents.DriverLocationUpdated(
                id, FleetEvents.DRIVER_LOCATION_UPDATED, 1, TIME, driver, lat, lon, TIME, FleetEvents.IdleActivity.WAITING),
                "DriverLocationUpdated", id);
        roundTrip(new FleetEvents.PickupReached(
                id, FleetEvents.PICKUP_REACHED, 1, TIME, ORDER_ID, assignment, driver, TIME, lat, lon),
                "PickupReached", id);
        roundTrip(new FleetEvents.DeliveryReached(
                id, FleetEvents.DELIVERY_REACHED, 1, TIME, ORDER_ID, assignment, driver, TIME, lat, lon),
                "DeliveryReached", id);
        roundTrip(new FleetEvents.DeliveryStarted(
                id, FleetEvents.DELIVERY_STARTED, 1, TIME, ORDER_ID, assignment, driver, TIME),
                "DeliveryStarted", id);
        roundTrip(new FleetEvents.DeliveryCompleted(
                id, FleetEvents.DELIVERY_COMPLETED, 1, TIME, ORDER_ID, assignment, driver, TIME),
                "DeliveryCompleted", id);
    }

    @Test
    void legacyLocationWithoutActivityStillValidates() {
        var driver = UUID.randomUUID();
        String legacy = """
                {"eventId":"%s","eventType":"DriverLocationReported","schemaVersion":1,
                 "occurredAt":"%s","driverId":"%s","latitude":40,"longitude":-73,"recordedAt":"%s"}
                """.formatted(UUID.randomUUID(), TIME, driver, TIME);
        var message = json.readValue(legacy, TripMessage.class);
        message.validate(driver.toString(), true);
        org.junit.jupiter.api.Assertions.assertNull(message.idleActivity());
    }

    private JsonNode roundTrip(Object event, String eventType, UUID eventId) {
        String encoded = json.writeValueAsString(event);
        JsonNode payload = json.readTree(encoded);

        assertEquals(event, json.readValue(encoded, event.getClass()));
        assertEquals(eventId.toString(), payload.path("eventId").asString());
        assertEquals(eventType, payload.path("eventType").asString());
        assertEquals(1, payload.path("schemaVersion").asInt());
        assertEquals(TIME.toString(), payload.path("occurredAt").asString());
        if (eventType.startsWith("DriverLocation")) {
            assertFalse(payload.has("orderId"));
            assertTrue(payload.path("latitude").isNumber());
            assertEquals(TIME.toString(), payload.path("recordedAt").asString());
        } else {
            assertEquals(ORDER_ID.toString(), payload.path("orderId").asString());
        }

        return payload;
    }
}