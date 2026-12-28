package com.logisticfleet.simulationservice;

import org.springframework.context.annotation.Profile;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static com.logisticfleet.events.FleetEvents.*;

@Component
@Profile("trip-workers")
record DriverReports(KafkaTemplate<String, String> kafka, JsonMapper json) {
    CompletableFuture<?> send(UUID driver, Point point, Instant recorded) {
        return send(driver, point, recorded, null);
    }

    CompletableFuture<?> send(UUID driver, Point point, Instant recorded, IdleActivity activity) {
        var report = new DriverLocationReported(UUID.randomUUID(), DRIVER_LOCATION_REPORTED, V1, recorded, driver,
                BigDecimal.valueOf(point.latitude()), BigDecimal.valueOf(point.longitude()), recorded, activity);
        return kafka.send(SIMULATION_TOPIC, driver.toString(), json.writeValueAsString(report));
    }
}
