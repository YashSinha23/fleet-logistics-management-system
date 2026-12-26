package com.logisticfleet.simulationservice;

import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import jakarta.annotation.PostConstruct;

import org.springframework.context.annotation.Profile;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.*;

@Component
@Profile("simulation-catalog")
class FleetCatalog {
    record Driver(UUID driverId, Point location, boolean available, boolean onBreak) {}
    private record Row(UUID driverId, Double latitude, Double longitude, Boolean available, boolean onBreak) {}

    private final RestClient fleet;
    private Map<UUID, Driver> drivers = Map.of();

    FleetCatalog(@Value("${FLEET_SERVICE_URL:http://127.0.0.1:8082}") String url,
                 @Value("${SIMULATION_CATALOG_KEY}") String key) {
        if (key.isBlank()) throw new IllegalArgumentException("Missing SIMULATION_CATALOG_KEY");
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(5000);
        fleet = RestClient.builder().baseUrl(url).requestFactory(factory)
                .defaultHeader("X-Simulation-Key", key).build();
    }

    @PostConstruct
    void load() {
        drivers = currentDrivers();
        LoggerFactory.getLogger(FleetCatalog.class).info("Loaded {} simulated drivers from Fleet", drivers.size());
    }

    Map<UUID, Driver> currentDrivers() {
        Row[] rows = fleet.get().uri("/internal/v1/simulated-drivers").retrieve().body(Row[].class);
        if (rows == null || rows.length == 0) {
            throw new IllegalStateException("Empty simulated catalog. Start Fleet with fleet-demo.");
        }
        var loaded = new HashMap<UUID, Driver>();
        for (Row row : rows) {
            var driver = new Driver(Objects.requireNonNull(row.driverId),
                    new Point(row.latitude, row.longitude), Objects.requireNonNull(row.available), row.onBreak);
            if (loaded.put(driver.driverId(), driver) != null) {
                throw new IllegalStateException("Duplicate simulated driver");
            }
        }
        return Map.copyOf(loaded);
    }

    boolean requestBreak(UUID id) {
        return Boolean.TRUE.equals(fleet.post().uri("/internal/v1/simulated-drivers/{id}/break", id)
                .retrieve().body(Boolean.class));
    }

    Map<UUID, UUID> activeAssignments() {
        var rows = fleet.get().uri("/internal/v1/simulated-drivers/active").retrieve().body(Active[].class);
        var active = new HashMap<UUID, UUID>();
        for (var row : Objects.requireNonNull(rows)) active.put(row.driverId(), row.assignmentId());
        return active;
    }

    private record Active(UUID driverId, UUID assignmentId) {}

    Map<UUID, Driver> drivers() {
        return drivers;
    }
}
