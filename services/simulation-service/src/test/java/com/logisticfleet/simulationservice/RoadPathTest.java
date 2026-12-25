package com.logisticfleet.simulationservice;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class RoadPathTest {
    @Test
    void usesCumulativeDistanceAcrossUnequalSegmentsAndClampsElapsedTime() {
        Point start = new Point(0., 0.), turn = new Point(0., 0.001), end = new Point(0.003, 0.001);
        var road = new RoadPath(new OsrmClient.Leg(445, 40, List.of(start, turn, turn, end)));
        assertEquals(start, road.at(-10));
        assertEquals(0.001, road.at(20).latitude(), 1e-8);
        assertEquals(0.001, road.at(20).longitude(), 1e-8);
        assertFalse(road.arrived(39));
        assertTrue(road.arrived(40));
        assertEquals(end, road.at(80));
    }

    @Test
    void alreadyAtPickup() {
        Point stop = new Point(40., -74.);
        var road = new RoadPath(new OsrmClient.Leg(0, 0, List.of(stop)));
        assertTrue(road.arrived(0));
        assertEquals(stop, road.at(0));
    }
}
