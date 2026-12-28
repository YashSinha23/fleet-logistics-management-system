package com.logisticfleet.simulationservice;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
class TripMap {
    record Snapshot(List<Point> toPickup, List<Point> toDelivery, double roadMeters,
                    Point position, double progress, Instant observedAt) {}

    // Never use the driver's current position to render a previous customer's trip.
    private final Map<UUID, Snapshot> active = new LinkedHashMap<>();
    private final LinkedHashMap<UUID, Snapshot> completed = new LinkedHashMap<>();

    synchronized void observe(UUID order, OsrmClient.Plan plan, Point point, double progress, Instant at) {
        active.put(order, new Snapshot(plan.toPickup().geometry(), plan.toDelivery().geometry(),
                plan.toPickup().distanceMeters() + plan.toDelivery().distanceMeters(), point, progress, at));
    }

    synchronized void remove(UUID order, boolean delivered) {
        var last = active.remove(order);
        if (delivered && last != null) {
            completed.put(order, last);
            if (completed.size() > 100) completed.pollFirstEntry();
        }
    }

    synchronized void restore(UUID order, Snapshot snapshot) {
        if (snapshot != null) active.put(order, snapshot);
    }

    synchronized Map<UUID, Snapshot> history() {
        return new LinkedHashMap<>(completed);
    }

    synchronized void restoreHistory(Map<UUID, Snapshot> history) {
        completed.putAll(history);
    }

    synchronized Snapshot active(UUID order) {
        return active.get(order);
    }

    synchronized Snapshot find(UUID order) {
        return active.getOrDefault(order, completed.get(order));
    }
}
