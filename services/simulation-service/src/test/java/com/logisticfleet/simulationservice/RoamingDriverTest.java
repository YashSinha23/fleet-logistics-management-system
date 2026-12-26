package com.logisticfleet.simulationservice;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class RoamingDriverTest {
    private static final long SECOND = 1_000_000_000L;
    private final Point start = new Point(40.75, -73.98);
    private final Point end = new Point(40.76, -73.98);
    private final RoamingDriver driver = new RoamingDriver(new UUID(1, 2), start, 42, 0);
    private final AtomicInteger calls = new AtomicInteger();

    private Point tick(int seconds, boolean available, Executor executor) {
        long now = seconds * SECOND;
        return driver.tick(now, now, available, 1, 30, executor, (from, to) -> {
            calls.incrementAndGet();
            return new OsrmClient.Leg(1112, 20, List.of(from, end));
        });
    }

    @Test
    void oneCachedLegMovesAtRealSpeedAndQueuesTheNextAtArrival() {
        assertEquals(start, tick(0, true, Runnable::run));
        tick(15, true, Runnable::run);
        assertEquals(start, tick(20, true, Runnable::run));
        assertEquals(40.755, tick(30, true, Runnable::run).latitude(), 1e-8);
        assertEquals(1, calls.get());
        assertEquals(end, tick(40, true, Runnable::run));
        assertEquals(2, calls.get());
    }

    @Test
    void claimFreezesMotionAndReleaseRequiresFreshAvailability() {
        tick(15, true, Runnable::run);
        tick(20, true, Runnable::run);
        Point current = tick(25, true, Runnable::run);
        assertNotEquals(start, current);
        assertEquals(current, driver.claim());
        assertNull(tick(30, true, Runnable::run));
        driver.release(end, 35 * SECOND);
        assertNull(driver.tick(36 * SECOND, 34 * SECOND, true, 1, 30, Runnable::run, (a,b) -> fail()));
        assertNull(tick(40, false, Runnable::run));
        assertEquals(end, tick(45, true, Runnable::run));
    }

    @Test
    void stalledRouteDoesNotBlockHeartbeatOrOverrideAnAssignment() {
        var queue = new ArrayDeque<Runnable>();
        assertEquals(start, tick(15, true, queue::add));
        assertNull(tick(20, true, queue::add));
        assertEquals(start, tick(45, true, queue::add));
        assertEquals(1, queue.size());
        assertEquals(start, driver.claim());
        queue.remove().run();
        assertNull(tick(50, true, queue::add));
        assertEquals(0, calls.get());
    }

    @Test
    void unavailableRoadIsRetriedWithoutTeleporting() {
        assertEquals(start, driver.tick(15 * SECOND, 0, true, 1, 30, Runnable::run, (a,b) -> null));
        assertNull(tick(20, true, Runnable::run));
        assertNull(tick(25, true, Runnable::run));
        assertEquals(0, calls.get());
        tick(30, true, Runnable::run);
        assertEquals(1, calls.get());
        assertEquals(start, driver.claim());
    }

    @Test
    void rejectsDetoursBadSnapsAndOffIslandGeometry() {
        var random = new SplittableRandom(27);
        for (int i = 0; i < 100; i++) {
            var destination = RoamingRoute.destination(start, random);
            assertNotNull(destination);
            assertTrue(RoamingRoute.usable(start, new OsrmClient.Leg(2000, 120, List.of(start, destination))));
        }
        assertFalse(RoamingRoute.usable(start, new OsrmClient.Leg(5000, 120, List.of(start, end))));
        assertFalse(RoamingRoute.usable(start, new OsrmClient.Leg(1000, 120,
                List.of(new Point(40.751, -73.98), end))));
        assertFalse(RoamingRoute.usable(start, new OsrmClient.Leg(2000, 120,
                List.of(start, new Point(40.75, -74.02), end))));
    }
}
