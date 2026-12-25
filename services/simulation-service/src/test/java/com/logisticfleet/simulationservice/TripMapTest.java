package com.logisticfleet.simulationservice;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TripMapTest {
    private final TripMap map = new TripMap();
    private final Point pickup = new Point(40.758, -73.98);
    private final Point drop = new Point(40.7484, -73.9857);
    private final OsrmClient.Snap start = new OsrmClient.Snap(pickup, 0);
    private final OsrmClient.Plan plan = new OsrmClient.Plan(start, start, new OsrmClient.Snap(drop, 0),
            new OsrmClient.Leg(0, 0, List.of(pickup)), new OsrmClient.Leg(1500, 120, List.of(pickup, drop)));

    @Test
    void releasedTripDisappearsAndCompletionKeepsOnlyItsOwnPosition() {
        UUID first = UUID.randomUUID(), next = UUID.randomUUID();
        map.observe(first, plan, drop, 2, Instant.now());
        map.remove(first, true);
        map.observe(next, plan, pickup, 1, Instant.now());
        assertEquals(drop, map.find(first).position());
        assertEquals(pickup, map.find(next).position());
        map.remove(next, false);
        assertNull(map.find(next));
    }

    @Test
    void completedHistoryIsBoundedIndependentlyOfActiveTrips() {
        UUID active = UUID.randomUUID();
        map.observe(active, plan, pickup, 1, Instant.now());
        for (int i = 0; i <= 100; i++) {
            UUID id = new UUID(0, i);
            map.observe(id, plan, drop, 2, Instant.now());
            map.remove(id, true);
        }
        assertNull(map.find(new UUID(0, 0)));
        assertNotNull(map.find(new UUID(0, 1)));
        assertNotNull(map.find(active));
    }
}
