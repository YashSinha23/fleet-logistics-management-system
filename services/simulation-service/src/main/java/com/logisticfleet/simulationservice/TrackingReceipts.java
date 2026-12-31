package com.logisticfleet.simulationservice;

import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Set;
import java.util.UUID;

@Component
@Profile("trip-workers")
class TrackingReceipts {
    private final RestClient tracking;

    TrackingReceipts(@Value("${TRACKING_SERVICE_URL:http://127.0.0.1:8084}") String url,
                     @Value("${SIMULATION_CATALOG_KEY}") String key) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1500);
        factory.setReadTimeout(2000);
        tracking = RestClient.builder().baseUrl(url).requestFactory(factory)
                .defaultHeader("X-Simulation-Key", key).build();
    }

    record Recovery(UUID assignmentId, UUID orderId, UUID driverId, java.time.Instant assignedAt,
                    double pickupLatitude, double pickupLongitude, double deliveryLatitude,
                    double deliveryLongitude, boolean pickedUp) {}

    Recovery recovery(UUID assignment) {
        return tracking.get().uri("/internal/v1/simulation-receipts/{id}/recovery", assignment)
                .retrieve().body(Recovery.class);
    }

    Set<UUID> accepted(UUID assignment) {
        try {
            var ids = tracking.get().uri("/internal/v1/simulation-receipts/{id}", assignment)
                    .retrieve().body(UUID[].class);
            return ids == null ? Set.of() : Set.of(ids);
        } catch (RestClientException failure) {
            // Tracking deduplicates event IDs even when its HTTP endpoint is down.
            LoggerFactory.getLogger(getClass()).warn("Receipts unavailable for {}, using idempotent replay: {}",
                    assignment, failure.getMessage());
            return Set.of();
        }
    }
}
