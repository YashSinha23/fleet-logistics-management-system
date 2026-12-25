package com.logisticfleet.simulationservice;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

@RestController
class TripMapController {
    private final TripMap trips;
    private final RestClient orders;

    TripMapController(TripMap trips, @Value("${ORDER_SERVICE_URL:http://127.0.0.1:8080}") String url) {
        this.trips = trips;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1500);
        factory.setReadTimeout(3000);
        orders = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    record TrackingView(JsonNode order, TripMap.Snapshot trip) {}

    @GetMapping("/api/v1/tracking/{id}")
    ResponseEntity<TrackingView> track(@PathVariable UUID id,
            @RequestHeader(value = "Authorization", defaultValue = "") String authorization) {
        if (!authorization.startsWith("Bearer ")) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        try {
            // Order verifies the caller's JWT and enforces ownership, even on direct loopback requests.
            var order = orders.get().uri("/api/v1/orders/{id}", id).header("Authorization", authorization)
                    .retrieve().body(JsonNode.class);
            if (order == null || !id.toString().equals(order.path("id").asString()))
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            var trip = switch (order.path("status").asString()) {
                case "ASSIGNED", "IN_TRANSIT", "DELIVERED" -> trips.find(id);
                default -> null;
            };
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new TrackingView(order, trip));
        } catch (HttpClientErrorException ex) {
            throw new ResponseStatusException(ex.getStatusCode());
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }
}
