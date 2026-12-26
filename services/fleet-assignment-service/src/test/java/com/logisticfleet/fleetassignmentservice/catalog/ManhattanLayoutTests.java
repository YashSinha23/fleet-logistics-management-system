package com.logisticfleet.fleetassignmentservice.catalog;

import com.logisticfleet.fleetassignmentservice.catalog.ManhattanLayout.Position;
import com.logisticfleet.fleetassignmentservice.driver.DriverRankingService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class ManhattanLayoutTests {
    @Test
    void repeatableLayoutSpansTheIslandWithSeparatedRoadStarts() {
        var slots = IntStream.rangeClosed(1, 100).boxed().collect(Collectors.toSet());
        var starts = ManhattanLayout.plan(0, slots, List.of(), Optional::of);
        assertEquals(100, ManhattanLayout.SIZE);
        assertEquals(slots, starts.keySet());
        assertEquals(starts, ManhattanLayout.plan(0, slots, List.of(), Optional::of));
        assertNotEquals(starts, ManhattanLayout.plan(42, slots, List.of(), Optional::of));
        assertTrue(starts.get(1).latitude() > 40.86);
        assertTrue(starts.get(100).latitude() < 40.715);
        for (int i = 1; i <= starts.size(); i++) {
            Position a = starts.get(i);
            for (int j = 1; j < i; j++) {
                Position b = starts.get(j);
                assertTrue(DriverRankingService.distanceKm(a.latitude(), a.longitude(),
                        b.latitude(), b.longitude()) >= 0.15);
            }
        }
    }

    @Test
    void checksSeparationAfterSnappingAndRespectsRetainedPositions() {
        var occupied = new Position(40.865, -73.927);
        var free = new Position(40.865, -73.923);
        var attempts = new AtomicInteger();
        var starts = ManhattanLayout.plan(0, Set.of(1), List.of(occupied), candidate ->
                switch (attempts.incrementAndGet()) {
                    case 1 -> Optional.empty();
                    case 2 -> Optional.of(new Position(40.0, -73.0));
                    case 3 -> Optional.of(occupied);
                    default -> Optional.of(free);
                });
        assertEquals(4, attempts.get());
        assertEquals(free, starts.get(1));
    }

    @Test
    void rejectsCollapsedRoadPositionsInsteadOfSilentlyStackingDrivers() {
        assertThrows(IllegalStateException.class, () -> ManhattanLayout.plan(0, Set.of(1, 2), List.of(),
                point -> Optional.of(new Position(40.865, -73.925))));
    }
}
