package com.logisticfleet.simulationservice;

import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

// Only the fleet coordinator changes state. Route workers return immutable results.
final class RoamingDriver {
    enum Activity {
        ROAMING, WAITING, REPOSITIONING, BREAK_REQUESTED, ON_BREAK;

        static Activity choose(int draw) {
            if (draw < 55) return ROAMING;
            if (draw < 80) return WAITING;
            if (draw < 95) return REPOSITIONING;
            return BREAK_REQUESTED;
        }
    }

    private final SplittableRandom random;
    private final IntSupplier draw;
    private final BooleanSupplier requestBreak;
    private Activity activity = Activity.ROAMING;
    private CompletableFuture<Boolean> breakRequest;
    private long waitingUntil;
    private Point position;
    private long started;
    private long nextRequest;
    private long nextReport;
    private RoadPath path;
    private CompletableFuture<OsrmClient.Leg> pending;
    private boolean claimed;
    private long released;

    RoamingDriver(UUID id, Point position, long seed, long now, BooleanSupplier requestBreak, IntSupplier draw) {
        this.requestBreak = requestBreak;
        this.draw = draw;
        this.position = position;
        released = now;
        random = new SplittableRandom(seed ^ id.getMostSignificantBits() ^ id.getLeastSignificantBits());
        nextRequest = now + TimeUnit.MILLISECONDS.toNanos(random.nextLong(15_000));
        nextReport = now;
    }

    record State(Point position, Activity activity, OsrmClient.Leg leg, double elapsedSeconds,
                 long waitRemaining, long routeDelay, boolean claimed) {}

    State snapshot(long now, double speed) {
        return new State(position, activity, path == null ? null : path.leg,
                path == null ? 0 : (now - started) / 1e9 * speed,
                Math.max(0, waitingUntil - now), Math.max(0, nextRequest - now), claimed);
    }

    void restore(State state, long now, double speed, long downtime) {
        position = state.position;
        // A break request may have succeeded without a response. The new Fleet roster decides.
        activity = state.activity == Activity.BREAK_REQUESTED ? Activity.ROAMING : state.activity;
        waitingUntil = now + Math.max(0, state.waitRemaining - downtime);
        nextRequest = now + Math.max(0, state.routeDelay - downtime);
        if (state.leg != null) {
            path = new RoadPath(state.leg);
            started = now - (long) (state.elapsedSeconds / speed * 1e9);
        }
    }

    void reportOnNextTick(long now) {
        nextReport = now;
    }

    Activity activity() {
        return activity;
    }

    Point claim() {
        if (breakRequest != null) breakRequest.cancel(false);
        breakRequest = null;
        claimed = true;
        stop();
        return position;
    }

    void release(Point last, long now, boolean delivered) {
        activity = delivered ? Activity.REPOSITIONING : Activity.ROAMING;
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
    Point tick(long now, long rosterRequested, boolean available, boolean onBreak, double speed, int heartbeatSeconds, Executor executor,
               BiFunction<Point, Point, OsrmClient.Leg> route) {
        if (claimed || rosterRequested - released < 0) return null;
        if (onBreak) {
            stop();
            activity = Activity.ON_BREAK;
            breakRequest = null;
            return heartbeat(now, heartbeatSeconds);
        }
        if (!available) {
            stop();
            return null;
        }
        if (activity == Activity.BREAK_REQUESTED) {
            if (!breakRequest.isDone()) return heartbeat(now, heartbeatSeconds);
            // Require a new Fleet read after the response, including ambiguous timeouts.
            released = now;
            activity = Activity.ROAMING;
            var completed = breakRequest;
            breakRequest = null;
            completed.join();
            return heartbeat(now, heartbeatSeconds);
        }
        if (activity == Activity.ON_BREAK) activity = Activity.ROAMING;
        if (activity == Activity.WAITING) {
            if (now - waitingUntil < 0) return heartbeat(now, heartbeatSeconds);
            activity = Activity.ROAMING;
        }
        if (pending != null && pending.isDone()) {
            var completed = pending;
            pending = null;
            nextRequest = now + TimeUnit.SECONDS.toNanos(10);
            var leg = completed.join();
            if (leg != null && RoamingRoute.usable(position, leg, activity == Activity.REPOSITIONING)) {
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
                Activity choice = Activity.choose(draw.getAsInt());
                if (choice == Activity.WAITING) {
                    waitingUntil = now + TimeUnit.SECONDS.toNanos(random.nextInt(15, 46));
                } else if (choice == Activity.BREAK_REQUESTED) {
                    breakRequest = CompletableFuture.supplyAsync(requestBreak::getAsBoolean, executor);
                }
                activity = choice;
            }
        }
        if ((activity == Activity.ROAMING || activity == Activity.REPOSITIONING)
                && path == null && pending == null && now - nextRequest >= 0) {
            Point from = position;
            Point to = RoamingRoute.destination(from, random, activity == Activity.REPOSITIONING);
            nextRequest = now + TimeUnit.SECONDS.toNanos(10);
            if (to != null) pending = CompletableFuture.supplyAsync(() -> route.apply(from, to), executor);
        }
        if (!moving) return heartbeat(now, heartbeatSeconds);
        nextReport = now + TimeUnit.SECONDS.toNanos(heartbeatSeconds);
        return position;
    }

    private Point heartbeat(long now, int heartbeatSeconds) {
        if (now - nextReport < 0) return null;
        nextReport = now + TimeUnit.SECONDS.toNanos(heartbeatSeconds);
        return position;
    }
}
