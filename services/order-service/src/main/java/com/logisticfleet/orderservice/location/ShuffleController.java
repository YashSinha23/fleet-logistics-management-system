package com.logisticfleet.orderservice.location;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@RestController
class ShuffleController {
    record Stop(String address, double latitude, double longitude) {}
    record Pair(Stop pickup, Stop delivery) {}

    private final List<Stop> stops;
    private final List<List<Stop>> destinations;

    ShuffleController(JsonMapper json) throws IOException {
        try (var input = getClass().getResourceAsStream("/shuffle-addresses.json")) {
            if (input == null) throw new IllegalStateException("Missing Shuffle addresses");
            stops = List.of(json.readValue(input, Stop[].class));
        }
        var addresses = new HashSet<String>();
        if (stops.isEmpty()) throw new IllegalStateException("Empty Shuffle dataset");
        for (Stop stop : stops) {
            if (stop.address() == null || stop.address().isBlank() || !addresses.add(stop.address())
                    || !Manhattan.covers(stop.latitude(), stop.longitude())) {
                throw new IllegalStateException("Invalid or duplicate Shuffle address");
            }
        }
        destinations = stops.stream().map(pickup -> stops.stream()
                .filter(delivery -> eligible(pickup, delivery)).toList()).toList();
        if (destinations.stream().anyMatch(List::isEmpty)) {
            throw new IllegalStateException("Shuffle pickup has no eligible destination");
        }
    }

    // Local approximation at Manhattan's latitude for demo selection only. OSRM supplies road distance.
    static boolean eligible(Stop a, Stop b) {
        double metres = Math.hypot((a.latitude() - b.latitude()) * 111200,
                (a.longitude() - b.longitude()) * 84200);
        return metres >= 800 && metres <= 4000;
    }

    @GetMapping("/api/v1/orders/locations/shuffle")
    Pair shuffle() {
        var random = ThreadLocalRandom.current();
        int index = random.nextInt(stops.size());
        var choices = destinations.get(index);
        return new Pair(stops.get(index), choices.get(random.nextInt(choices.size())));
    }
}
