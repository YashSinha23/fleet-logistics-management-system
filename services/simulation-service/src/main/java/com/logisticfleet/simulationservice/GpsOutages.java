package com.logisticfleet.simulationservice;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

// Connectivity follows a driver across assignments. Only real elapsed time advances it.
@Component
@Profile("trip-workers")
final class GpsOutages {
    private static final Logger log = LoggerFactory.getLogger(GpsOutages.class);
    private final SplittableRandom random;
    private final int percent, minSeconds, maxSeconds;
    private final long warmup;
    private final Map<UUID, Long> offlineUntil = new HashMap<>();
    private final Map<UUID, Long> protectedUntil = new HashMap<>();
    private Long started;

    GpsOutages(@Value("${simulation.seed}") long seed,
               @Value("${simulation.gps.percent}") int percent,
               @Value("${simulation.gps.min-seconds}") int minSeconds,
               @Value("${simulation.gps.max-seconds}") int maxSeconds,
               @Value("${simulation.gps.warmup-seconds}") int warmupSeconds) {
        if (percent < 0 || percent > 100 || minSeconds < 1 || maxSeconds < minSeconds
                || maxSeconds > 86400 || warmupSeconds < 0 || warmupSeconds > 86400)
            throw new IllegalArgumentException("Invalid simulation.gps percentage or real-time intervals");
        this.percent = percent;
        this.minSeconds = minSeconds;
        this.maxSeconds = maxSeconds;
        this.warmup = TimeUnit.SECONDS.toNanos(warmupSeconds);
        this.random = new SplittableRandom(seed);
    }

    record State(long warmupRemaining, Map<UUID, Long> offline, Map<UUID, Long> protectedDrivers) {}

    synchronized State snapshot(long now) {
        return new State(started == null ? warmup : Math.max(0, warmup - (now - started)),
                remaining(offlineUntil, now), remaining(protectedUntil, now));
    }

    private static Map<UUID, Long> remaining(Map<UUID, Long> deadlines, long now) {
        var result = new HashMap<UUID, Long>();
        deadlines.forEach((id, end) -> result.put(id, Math.max(0, end - now)));
        return result;
    }

    synchronized void restore(State state, Set<UUID> drivers, long now, long downtime) {
        if (percent == 0) return;
        started = now - warmup + Math.max(0, state.warmupRemaining - downtime);
        state.offline.forEach((id, left) -> {
            // Leave expired entries for rotate() so they receive the normal recovery grace period.
            if (drivers.contains(id)) offlineUntil.put(id, now + Math.max(0, left - downtime));
        });
        state.protectedDrivers.forEach((id, left) -> {
            if (drivers.contains(id) && left > downtime) protectedUntil.put(id, now + left - downtime);
        });
    }

    synchronized boolean online(UUID driver) {
        return !offlineUntil.containsKey(driver);
    }

    synchronized Set<UUID> rotate(Set<UUID> drivers, long now) {
        if (started == null) started = now;
        if (percent == 0 || now - started < warmup) return Set.of();

        var recovered = new HashSet<UUID>();
        offlineUntil.forEach((id, deadline) -> {
            if (now - deadline >= 0) recovered.add(id);
        });
        for (UUID id : recovered) {
            offlineUntil.remove(id);
            // Give each returning driver time to report even in a fleet-wide outage drill.
            protectedUntil.put(id, now + TimeUnit.SECONDS.toNanos(60));
            log.info("GPS restored for {}", id);
        }
        protectedUntil.values().removeIf(deadline -> now - deadline >= 0);
        int target = Math.round(drivers.size() * percent / 100f);
        if (offlineUntil.size() < target) {
            var candidates = new ArrayList<>(drivers);
            candidates.removeAll(offlineUntil.keySet());
            candidates.removeAll(protectedUntil.keySet());
            candidates.sort(null);
            while (offlineUntil.size() < target && !candidates.isEmpty()) {
                UUID id = candidates.remove(random.nextInt(candidates.size()));
                int seconds = random.nextInt(minSeconds, maxSeconds + 1);
                offlineUntil.put(id, now + TimeUnit.SECONDS.toNanos(seconds));
                log.info("GPS interrupted for {} for {} real seconds", id, seconds);
            }
        }
        return recovered;
    }
}
