package com.logisticfleet.simulationservice;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/simulation")
class RoutingController {
    private final OsrmClient client;

    RoutingController(OsrmClient client) {
        this.client = client;
    }

    record Trip(@Valid @NotNull Point driverStart, @Valid @NotNull Point pickup,
                @Valid @NotNull Point delivery) {}

    @GetMapping("/health")
    Map<String, String> health() {
        return Map.of("status", "UP");
    }

    @PostMapping("/snap")
    OsrmClient.Snap snap(@Valid @RequestBody Point point) {
        return client.snap(point);
    }

    @PostMapping("/route")
    OsrmClient.Plan route(@Valid @RequestBody Trip trip) {
        return client.route(trip.driverStart(), trip.pickup(), trip.delivery());
    }
}
