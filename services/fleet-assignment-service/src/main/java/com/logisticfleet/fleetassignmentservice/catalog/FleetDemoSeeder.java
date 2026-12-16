package com.logisticfleet.fleetassignmentservice.catalog;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import com.logisticfleet.fleetassignmentservice.driver.DriverStateRepository;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Component
@Profile("fleet-demo")
public class FleetDemoSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(FleetDemoSeeder.class);
    private static final int DRIVER_COUNT = 100;

    private final FleetCatalogRepository catalog;
    private final DriverStateRepository driverState;

    public FleetDemoSeeder(FleetCatalogRepository catalog, DriverStateRepository driverState) {
        this.catalog = catalog;
        this.driverState = driverState;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int driversAdded = 0;
        int vehiclesAdded = 0;
        int locationsAdded = 0;
        OffsetDateTime recordedAt = OffsetDateTime.now(ZoneOffset.UTC);

        for (int number = 1; number <= DRIVER_COUNT; number++) {
            String suffix = String.format(Locale.ROOT, "%03d", number);
            UUID driverId = demoId("driver", suffix);

            driversAdded += catalog.insertDriver(driverId, "Demo Driver " + suffix, true);
            vehiclesAdded += catalog.insertVehicle(
                    demoId("vehicle", suffix), driverId, "SIM-NYC-" + suffix, "CAR");

            int gridIndex = number - 1;
            double latitude = 40.7527 + (gridIndex / 10) * 0.0002;
            double longitude = -73.9842 + (gridIndex % 10) * 0.00022;

            if (driverState.initializeLocation(driverId, latitude, longitude, recordedAt)) {
                driverState.setAvailable(driverId, true);
                locationsAdded++;
            }
        }

        log.info("Fleet demo seed added {} drivers, {} vehicles, and {} locations",
                driversAdded, vehiclesAdded, locationsAdded);
    }

    private static UUID demoId(String kind, String suffix) {
        String name = "fleet-demo:" + kind + ":" + suffix;
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }
}