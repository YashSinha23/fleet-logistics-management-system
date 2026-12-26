package com.logisticfleet.simulationservice;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TripTimingTest {
    private final SimulationRules rules = new SimulationRules(5, 30, 10, 0, 30, 90, 60, 90);
    private final UUID assignment = new UUID(1, 2);

    @Test
    void fixedWaitAndDisabledDelaysAreSupported() {
        var fixed = new SimulationRules(5, 30, 10, 42, 12, 12, 0, 0);
        assertEquals(new TripTiming(12, 0, 0), TripTiming.forAssignment(assignment, route(20), fixed));
    }

    private OsrmClient.Plan route(double seconds) {
        var start = new Point(40., -74.);
        var via = new Point(40.001, -74.);
        var end = new Point(40.002, -74.);
        return new OsrmClient.Plan(new OsrmClient.Snap(start, 0), new OsrmClient.Snap(via, 0),
                new OsrmClient.Snap(end, 0), new OsrmClient.Leg(100, seconds, List.of(start, via)),
                new OsrmClient.Leg(110, seconds, List.of(via, end)));
    }

    @Test
    void sameAssignmentHasRepeatableDelaysIndependentOfEstimate() {
        var timing = TripTiming.forAssignment(assignment, route(20), rules);
        assertEquals(timing, TripTiming.forAssignment(assignment, route(200), rules));
        assertTrue(timing.waitSeconds() >= 30 && timing.waitSeconds() <= 90);
        assertEquals(0, TripTiming.forAssignment(assignment, route(0), rules).pickupDelaySeconds());
    }

    @Test
    void delaysAffectTravelButDoNotRewriteOsrmEstimates() {
        var timing = new TripTiming(40, 15, 30);
        var plan = route(20);
        var road = new RoadPath(plan.toPickup(), timing.pickupDelaySeconds());
        assertFalse(road.arrived(20));
        assertTrue(road.arrived(35));
        var data = timing.measurements(assignment, plan, 150);
        assertEquals(210, data.roadMeters());
        assertEquals(40, data.estimatedSeconds());
        assertEquals(150, data.actualSeconds());
        assertThrows(IllegalArgumentException.class, () -> timing.measurements(assignment, plan, 50));
    }
}
