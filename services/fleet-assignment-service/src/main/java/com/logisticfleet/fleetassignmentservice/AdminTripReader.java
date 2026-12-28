package com.logisticfleet.fleetassignmentservice;

import com.logisticfleet.fleetassignmentservice.driver.FleetSnapshotReader;
import com.logisticfleet.fleetassignmentservice.driver.FleetSnapshotReader.Assignment;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
class AdminTripReader {
    record Stop(String address, double latitude, double longitude) {}
    record Stops(Stop pickup, Stop delivery) {}
    record Point(double latitude, double longitude) {}
    record Route(List<Point> toPickup, List<Point> toDelivery, double roadMeters,
                 Point position, double progress, Instant observedAt) {}
    enum RouteStatus { READY, PENDING, UNAVAILABLE }
    record Trip(UUID driverId, Assignment assignment, Stops stops, RouteStatus routeStatus, Route route) {}

    private final FleetSnapshotReader fleet;
    private final RestClient orders;
    private final RestClient simulation;
    private final String key;

    AdminTripReader(FleetSnapshotReader fleet,
                    @Value("${ORDER_SERVICE_URL:http://127.0.0.1:8080}") String orderUrl,
                    @Value("${SIMULATION_SERVICE_URL:http://127.0.0.1:8085}") String simulationUrl,
                    @Value("${SIMULATION_CATALOG_KEY:}") String key) {
        this.fleet = fleet;
        this.key = key;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1000);
        factory.setReadTimeout(2500);
        orders = RestClient.builder().baseUrl(orderUrl).requestFactory(factory).build();
        simulation = RestClient.builder().baseUrl(simulationUrl).requestFactory(factory).build();
    }

    Trip read(UUID driver, String authorization) {
        var assignment = fleet.details(driver).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND))
                .assignment();
        if (assignment == null) return null;

        Stops stops;
        try {
            stops = orders.get().uri("/internal/v1/admin/assignments/{id}/stops?driverId={driver}&orderId={order}",
                            assignment.assignmentId(), driver, assignment.orderId())
                    .header(HttpHeaders.AUTHORIZATION, authorization).retrieve().body(Stops.class);
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }

        Route route = null;
        RouteStatus status = RouteStatus.UNAVAILABLE;
        if (!key.isBlank() && stops != null) {
            try {
                route = simulation.get().uri("/internal/v1/assignments/{id}/route?driverId={driver}&orderId={order}",
                                assignment.assignmentId(), driver, assignment.orderId())
                        .header("X-Simulation-Key", key).retrieve().body(Route.class);
                status = route == null ? RouteStatus.PENDING : RouteStatus.READY;
            } catch (RestClientException ex) {
                // Stops remain useful while Simulation is offline.
                status = RouteStatus.UNAVAILABLE;
            }
        }
        // Do not hold a database transaction across HTTP calls or return an obsolete assignment.
        var current = fleet.details(driver).map(FleetSnapshotReader.Details::assignment).orElse(null);
        if (current == null) return null;
        if (!current.assignmentId().equals(assignment.assignmentId()))
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        return new Trip(driver, current, stops, stops == null ? RouteStatus.PENDING : status, route);
    }
}
