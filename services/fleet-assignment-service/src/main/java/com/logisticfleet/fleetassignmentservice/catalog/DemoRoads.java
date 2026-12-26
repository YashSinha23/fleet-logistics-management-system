package com.logisticfleet.fleetassignmentservice.catalog;

import com.logisticfleet.fleetassignmentservice.catalog.ManhattanLayout.Position;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Optional;

// Bootstrap only. Simulation still owns live routes and movement.
@Component
@Profile("fleet-demo")
class DemoRoads {
    private final RestClient http;

    DemoRoads(@Value("${osrm.base-url:http://127.0.0.1:5000}") String url) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(5000);
        http = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    private record Waypoint(List<Double> location, Double distance) {}
    private record Reply(String code, List<Waypoint> waypoints, List<Route> routes) {}
    private record Route(Double distance) {}

    Optional<Position> toMidtown(Position candidate) {
        // A route to the sample pickup proves connectivity, unlike a nearest-road lookup alone.
        var reply = http.get().uri("/route/v1/driving/{lon},{lat};-73.98,40.758?overview=false&radiuses=100;100",
                        candidate.longitude(), candidate.latitude())
                .retrieve().onStatus(status -> status.value() == 400, (request, response) -> {
                    // OSRM reports a missing segment as HTTP 400 with a JSON code.
                }).body(Reply.class);
        if (reply != null && ("NoSegment".equals(reply.code) || "NoRoute".equals(reply.code))) {
            return Optional.empty();
        }
        if (reply == null || !"Ok".equals(reply.code) || reply.waypoints == null || reply.waypoints.size() != 2
                || reply.routes == null || reply.routes.isEmpty() || reply.routes.getFirst() == null
                || reply.routes.getFirst().distance == null || !(reply.routes.getFirst().distance >= 0)
                || !Double.isFinite(reply.routes.getFirst().distance)) {
            throw new IllegalStateException("Invalid OSRM route response while placing demo drivers");
        }
        for (var point : reply.waypoints) {
            if (point == null || point.distance == null || !(point.distance >= 0)
                    || point.location == null || point.location.size() != 2 || point.location.stream().anyMatch(v -> v == null || !Double.isFinite(v))) {
                throw new IllegalStateException("Invalid OSRM waypoint while placing demo drivers");
            }
            if (point.distance > 100) return Optional.empty();
        }
        var start = reply.waypoints.getFirst().location;
        return Optional.of(new Position(start.getLast(), start.getFirst()));
    }
}
