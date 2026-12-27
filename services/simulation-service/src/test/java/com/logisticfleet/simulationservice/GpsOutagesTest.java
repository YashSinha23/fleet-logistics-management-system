package com.logisticfleet.simulationservice;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class GpsOutagesTest {
    private static final long SECOND = 1_000_000_000L;
    private final Set<UUID> drivers = IntStream.range(0, 100)
            .mapToObj(i -> new UUID(1, i)).collect(Collectors.toSet());

    private Set<UUID> offline(GpsOutages gps) {
        return drivers.stream().filter(id -> !gps.online(id)).collect(Collectors.toSet());
    }

    @Test
    void interruptionAndReconnectGraceSurviveProcessClockChange() {
        var gps = new GpsOutages(42, 100, 120, 120, 0);
        gps.rotate(drivers, 0);
        var resumed = new GpsOutages(42, 100, 120, 120, 0);
        resumed.restore(gps.snapshot(40 * SECOND), drivers, 0, 60 * SECOND);
        assertEquals(drivers, offline(resumed));
        assertTrue(resumed.rotate(drivers, 19 * SECOND).isEmpty());
        assertEquals(drivers, resumed.rotate(drivers, 20 * SECOND));
        var again = new GpsOutages(42, 100, 120, 120, 0);
        again.restore(resumed.snapshot(20 * SECOND), drivers, 0, 10 * SECOND);
        again.rotate(drivers, 49 * SECOND);
        assertTrue(offline(again).isEmpty());
    }

    @Test
    void rotatesExactlyFiveWithRealTimeDeadlinesAndReproducibleSelection() {
        var gps = new GpsOutages(42, 5, 120, 300, 30);
        gps.rotate(drivers, 0);
        gps.rotate(drivers, 30 * SECOND - 1);
        assertTrue(offline(gps).isEmpty());
        gps.rotate(drivers, 30 * SECOND);
        var initial = offline(gps);
        assertEquals(5, initial.size());
        var replay = new GpsOutages(42, 5, 120, 300, 0);
        replay.rotate(drivers, 0);
        assertEquals(initial, offline(replay));
        assertTrue(gps.rotate(drivers, 150 * SECOND - 1).isEmpty());
        assertEquals(initial, gps.rotate(drivers, 330 * SECOND));
        assertEquals(5, offline(gps).size());
        assertTrue(initial.stream().allMatch(gps::online));
    }

    @Test
    void disabledAndFleetWideModesHaveExplicitRecovery() {
        var disabled = new GpsOutages(0, 0, 120, 300, 0);
        disabled.rotate(drivers, 0);
        assertTrue(offline(disabled).isEmpty());
        var gps = new GpsOutages(0, 100, 120, 120, 0);
        gps.rotate(drivers, 0);
        assertEquals(drivers, offline(gps));
        assertEquals(drivers, gps.rotate(drivers, 120 * SECOND));
        gps.rotate(drivers, 179 * SECOND);
        assertTrue(offline(gps).isEmpty());
        gps.rotate(drivers, 180 * SECOND);
        assertEquals(drivers, offline(gps));
    }

    @Test
    void rejectsInvalidSettings() {
        assertThrows(IllegalArgumentException.class, () -> new GpsOutages(0, 101, 1, 10, 0));
        assertThrows(IllegalArgumentException.class, () -> new GpsOutages(0, 5, 0, 10, 0));
        assertThrows(IllegalArgumentException.class, () -> new GpsOutages(0, 5, 20, 10, 0));
        assertThrows(IllegalArgumentException.class, () -> new GpsOutages(0, 5, 1, 10, -1));
    }
}
