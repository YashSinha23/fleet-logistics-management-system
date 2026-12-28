package com.logisticfleet.fleetassignmentservice.driver;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static com.logisticfleet.fleetassignmentservice.driver.FleetSnapshotReader.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class FleetSnapshotReaderTests {
    private static final Instant NOW = Instant.parse("2026-12-28T10:00:00Z");

    @Test
    void idleWindowIncludesExactlyNinetySeconds() {
        var boundary = NOW.minusSeconds(90);
        assertEquals(GpsHealth.FRESH, classify(Activity.WAITING, new Position(40, -73, boundary), NOW));
        assertEquals(GpsHealth.STALE, classify(Activity.ROAMING, new Position(40, -73, boundary.minusNanos(1)), NOW));
    }

    @Test
    void activeTripsRequireAFixYoungerThanThirtySeconds() {
        var boundary = NOW.minusSeconds(30);
        for (Activity active : new Activity[]{Activity.ASSIGNED, Activity.DELIVERING}) {
            assertEquals(GpsHealth.STALE, classify(active, new Position(40, -73, boundary), NOW));
            assertEquals(GpsHealth.FRESH, classify(active, new Position(40, -73, boundary.plusNanos(1)), NOW));
        }
    }

    @Test
    void unknownActivityDoesNotImplyMissingGps() {
        assertEquals(GpsHealth.FRESH, classify(Activity.UNKNOWN, new Position(40, -73, NOW), NOW));
        assertEquals(GpsHealth.NO_POSITION, classify(Activity.DELIVERING, null, NOW));
    }
}
