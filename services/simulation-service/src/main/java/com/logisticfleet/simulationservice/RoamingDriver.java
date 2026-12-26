package com.logisticfleet.simulationservice;

import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;

// Only the fleet coordinator changes state. Route workers return immutable results.
final class RoamingDriver {
    private final SplittableRandom random;
    private Point position;
    private long started;
    private long nextRequest;
    private long nextReport;
    private RoadPath path;
    private CompletableFuture<OsrmClient.Leg> pending;
    private boolean claimed;
    private long released;

    RoamingDriver(UUID id, Point position, long seed, long now) {
        this.position = position;
        released = now;
        random = new SplittableRandom(seed ^ id.getMostSignificantBits() ^ id.getLeastSignificantBits());
        nextRequest = now + TimeUnit.MILLISECONDS.toNanos(random.nextLong(15_000));
        nextReport = now;
    }

    Point claim() {
        claimed = true;
        stop();
        return position;
    }

    void release(Point last, long now) {
        position = last;
        claimed = false;
        released = now;
        nextRequest = nextReport = now;
    }

    private void stop() {
        path = null;
        if (pending != null) pending.cancel(false);
        pending = null;
    }

    // Null means no GPS update is due this tick. Failed routes leave the driver in place.
    Point tick(long now, long rosterRequested, boolean available, double speed, int heartbeatSeconds, Executor executor,
               BiFunction<Point, Point, OsrmClient.Leg> route) {
        if (claimed || !available || rosterRequested - released < 0) {
            stop();
            return null;
        }
        if (pending != null && pending.isDone()) {
            var completed = pending;
            pending = null;
            nextRequest = now + TimeUnit.SECONDS.toNanos(10);
            var leg = completed.join();
            if (leg != null && RoamingRoute.usable(position, leg)) {
                path = new RoadPath(leg);
                started = now;
            }
        }

        boolean moving = path != null;
        if (moving) {
            double elapsed = (now - started) / 1e9 * speed;
            position = path.at(elapsed);
            if (path.arrived(elapsed)) {
                path = null;
                nextRequest = now;
            }
        }
        if (path == null && pending == null && now - nextRequest >= 0) {
            Point from = position;
            Point to = RoamingRoute.destination(from, random);
            nextRequest = now + TimeUnit.SECONDS.toNanos(10);
            if (to != null) pending = CompletableFuture.supplyAsync(() -> route.apply(from, to), executor);
        }
        if (!moving && now - nextReport < 0) return null;
        nextReport = now + TimeUnit.SECONDS.toNanos(heartbeatSeconds);
        return position;
    }
}
