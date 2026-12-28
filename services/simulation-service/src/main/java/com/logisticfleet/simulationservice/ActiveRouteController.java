package com.logisticfleet.simulationservice;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

@RestController
@Profile("trip-workers")
class ActiveRouteController {
    private final TripWorker worker;
    private final String key;

    ActiveRouteController(TripWorker worker, @Value("${SIMULATION_CATALOG_KEY}") String key) {
        this.worker = worker;
        this.key = key;
    }

    @GetMapping("/internal/v1/assignments/{id}/route")
    ResponseEntity<TripMap.Snapshot> route(@PathVariable UUID id, @RequestParam UUID driverId,
            @RequestParam UUID orderId, @RequestHeader(value = "X-Simulation-Key", defaultValue = "") String supplied) {
        if (key.isBlank() || !MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8),
                supplied.getBytes(StandardCharsets.UTF_8))) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(worker.activeMap(driverId, id, orderId));
    }
}
