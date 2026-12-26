package com.logisticfleet.fleetassignmentservice.catalog;

import com.logisticfleet.fleetassignmentservice.assignment.AssignmentRepository;
import com.logisticfleet.fleetassignmentservice.catalog.ManhattanLayout.Position;
import com.logisticfleet.fleetassignmentservice.driver.DriverStateRepository;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

@Component
@Profile("fleet-demo")
class FleetDemoSeeder implements ApplicationRunner {
    private final FleetCatalogRepository catalog;
    private final DriverStateRepository state;
    private final AssignmentRepository assignments;
    private final TransactionTemplate transaction;
    private final DemoRoads roads;
    private final Environment environment;
    private final long seed;

    FleetDemoSeeder(FleetCatalogRepository catalog, DriverStateRepository state, AssignmentRepository assignments,
                    TransactionTemplate transaction, DemoRoads roads, Environment environment,
                    @Value("${fleet.demo.seed:0}") long seed) {
        this.catalog = catalog;
        this.state = state;
        this.assignments = assignments;
        this.transaction = transaction;
        this.roads = roads;
        this.environment = environment;
        this.seed = seed;
    }

    private record Existing(Position point, OffsetDateTime recordedAt, boolean idle) {}

    @Override
    public void run(ApplicationArguments args) {
        boolean redistribute = args.containsOption("redistribute-idle");
        if (redistribute && (!args.getOptionValues("redistribute-idle").isEmpty()
                || !Arrays.equals(environment.getActiveProfiles(), new String[]{"fleet-demo"})
                || !"none".equals(environment.getProperty("spring.main.web-application-type")))) {
            throw new IllegalArgumentException("Use --redistribute-idle only with fleet-demo alone and "
                    + "--spring.main.web-application-type=none");
        }

        var slots = new LinkedHashMap<UUID, Integer>();
        for (int n = 1; n <= ManhattanLayout.SIZE; n++) slots.put(demoId("driver", suffix(n)), n);
        var targets = new HashSet<>(slots.values());
        var retained = new ArrayList<Position>();
        var previous = new HashMap<Integer, Existing>();
        for (var row : catalog.demoLocations(slots.keySet())) {
            if (!row.simulated()) throw new IllegalStateException("Non-demo driver occupies demo slot");
            if (row.recordedAt() != null) {
                previous.put(slots.get(row.id()), new Existing(new Position(row.latitude(), row.longitude()),
                        row.recordedAt(), row.idle()));
            }
        }
        previous.forEach((slot, existing) -> {
            if (!redistribute || !existing.idle) {
                targets.remove(slot);
                retained.add(existing.point);
            }
        });
        if (redistribute) targets.retainAll(previous.keySet());

        // Plan before taking locks. A routing failure must leave the old layout intact.
        var starts = ManhattanLayout.plan(seed, targets, retained, roads::toMidtown);
        transaction.executeWithoutResult(status -> {
            var now = OffsetDateTime.now(ZoneOffset.UTC);
            for (var entry : slots.entrySet()) {
                UUID id = entry.getKey();
                int n = entry.getValue();
                var point = starts.get(n);
                if (redistribute) {
                    if (point == null) continue;
                    var locked = assignments.lockAvailableDriver(id);
                    if (locked.isEmpty() || !locked.get().recordedAt().isEqual(previous.get(n).recordedAt)
                            || !state.recordLocation(id, point.latitude(), point.longitude(), now)) {
                        throw new IllegalStateException("Demo fleet changed. Stop Fleet and Simulation and retry.");
                    }
                } else {
                    String suffix = suffix(n);
                    catalog.insertDriver(id, "Demo Driver " + suffix, true);
                    catalog.insertVehicle(demoId("vehicle", suffix), id, "SIM-NYC-" + suffix, "CAR");
                    if (point != null && state.initializeLocation(id, point.latitude(), point.longitude(), now)) {
                        state.setAvailable(id, true);
                    }
                }
            }
        });
        LoggerFactory.getLogger(FleetDemoSeeder.class).info("Demo layout seed {}, {} starts planned, redistribute={}",
                seed, starts.size(), redistribute);
    }

    private static String suffix(int number) {
        return String.format(Locale.ROOT, "%03d", number);
    }

    private static UUID demoId(String kind, String suffix) {
        String name = "fleet-demo:" + kind + ":" + suffix;
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }
}
