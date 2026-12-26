package com.logisticfleet.simulationservice;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.LoggerFactory;
import org.slf4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.*;

@Component
@Profile("trip-workers")
class RoamingFleet {
    private static final Logger log = LoggerFactory.getLogger(RoamingFleet.class);
    private final FleetCatalog catalog;
    private final OsrmClient roads;
    private final DriverReports reports;
    private final SimulationRules rules;
    private final double speed;
    private final GpsOutages gps;
    private final Map<UUID, RoamingDriver> drivers = new HashMap<>();
    private final ScheduledExecutorService clock = Executors.newScheduledThreadPool(2);
    private final ExecutorService routes = new ThreadPoolExecutor(4, 4, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(100), Thread.ofPlatform().name("roaming-route-", 0).factory());
    // Keep broker backpressure off the movement clock and bound queued GPS samples.
    private final ExecutorService publisher = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(100), Thread.ofPlatform().name("roaming-gps").factory());
    private record Roster(long requested, Map<UUID, FleetCatalog.Driver> rows) {}
    private volatile Roster roster;

    RoamingFleet(FleetCatalog catalog, OsrmClient roads, DriverReports reports, SimulationRules rules, GpsOutages gps,
                 @Value("${simulation.roaming-speed}") double speed) {
        if (!Double.isFinite(speed) || speed <= 0 || speed > 100)
            throw new IllegalArgumentException("simulation.roaming-speed must be positive and at most 100");
        this.catalog = catalog;
        this.roads = roads;
        this.reports = reports;
        this.rules = rules;
        this.speed = speed;
        this.gps = gps;
    }

    @PostConstruct
    void initialize() {
        for (var driver : catalog.drivers().values()) {
            try {
                Point point = roads.snap(driver.location()).location();
                UUID id = driver.driverId();
                var choices = new SplittableRandom(rules.seed() ^ id.getMostSignificantBits());
                drivers.put(id, new RoamingDriver(id, point, rules.seed(), System.nanoTime(),
                        () -> catalog.requestBreak(id), () -> choices.nextInt(100)));
            } catch (ResponseStatusException ex) {
                if (ex.getStatusCode().value() != 422) throw ex;
                log.warn("Skipping unsnappable simulated driver {}", driver.driverId());
            }
        }
        if (drivers.isEmpty()) throw new IllegalStateException("No road positions available");
        roster = new Roster(System.nanoTime(), catalog.drivers());
        clock.scheduleWithFixedDelay(this::refresh, 0, rules.tickSeconds(), TimeUnit.SECONDS);
        clock.scheduleAtFixedRate(this::move, 0, rules.tickSeconds(), TimeUnit.SECONDS);
    }

    private void refresh() {
        try {
            roster = new Roster(System.nanoTime(), catalog.currentDrivers());
        } catch (RuntimeException ex) {
            roster = new Roster(System.nanoTime(), Map.of());
            log.warn("Pausing roaming until Fleet is reachable", ex);
        }
    }

    private void move() {
        var snapshot = roster;
        var recovered = gps.rotate(drivers.keySet(), System.nanoTime());
        for (var entry : drivers.entrySet()) {
            UUID id = entry.getKey();
            try {
                var row = snapshot.rows.get(id);
                Point point;
                Instant recorded;
                synchronized (this) {
                    if (recovered.contains(id)) entry.getValue().reportOnNextTick(System.nanoTime());
                    var prior = entry.getValue().activity();
                    point = entry.getValue().tick(System.nanoTime(), snapshot.requested, row != null && row.available(),
                            row != null && row.onBreak(), speed, rules.idleHeartbeatSeconds(), routes, this::route);
                    recorded = Instant.now();
                    if (entry.getValue().activity() != prior) {
                        log.info("Driver {} activity {}", id, entry.getValue().activity());
                    }
                }
                if (point != null && gps.online(id)) publisher.execute(() -> publish(id, point, recorded));
            } catch (RuntimeException ex) {
                log.warn("Roaming update failed for {}", id, ex);
            }
        }
    }

    private void publish(UUID id, Point point, Instant recorded) {
        try {
            if (!gps.online(id)) return;
            reports.send(id, point, recorded).whenComplete((result, failure) -> {
                if (failure != null) log.warn("Failed to publish roaming position for {}", id, failure);
            });
        } catch (RuntimeException ex) {
            log.warn("Failed to submit roaming position for {}", id, ex);
        }
    }

    private OsrmClient.Leg route(Point from, Point to) {
        try {
            return roads.roamingLeg(from, to);
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode().value() != 422) log.warn("Roaming route unavailable: {}", ex.getMessage());
            return null;
        }
    }

    synchronized Point claim(UUID id) {
        var driver = drivers.get(id);
        if (driver == null) throw new IllegalArgumentException("Unknown simulated driver");
        return driver.claim();
    }

    synchronized void release(UUID id, Point last, boolean delivered) {
        drivers.get(id).release(last, System.nanoTime(), delivered);
    }

    @PreDestroy
    void shutdown() {
        clock.shutdownNow();
        routes.shutdownNow();
        publisher.shutdownNow();
    }
}
