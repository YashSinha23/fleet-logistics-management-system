package com.logisticfleet.trackingservice;

import com.logisticfleet.events.TripMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.OffsetDateTime;
import java.util.UUID;

@Component
@Profile("trip-workers")
class ArrivalValidator {
    private final RestClient auth, orders, fleet;
    private final String secret;

    ArrivalValidator(@Value("${AUTH_SERVICE_URL:http://127.0.0.1:8081}") String authUrl,
                     @Value("${ORDER_SERVICE_URL:http://127.0.0.1:8080}") String orderUrl,
                     @Value("${FLEET_SERVICE_URL:http://127.0.0.1:8082}") String fleetUrl,
                     @Value("${TRACKING_SERVICE_KEY}") String secret) {
        if (secret.isBlank()) throw new IllegalArgumentException("Missing Tracking service key");
        this.secret = secret;
        auth = client(authUrl);
        orders = client(orderUrl);
        fleet = client(fleetUrl);
    }

    private static RestClient client(String url) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1500);
        factory.setReadTimeout(2500);
        return RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    private record Token(String accessToken, String tokenType, String expiresAt) {}
    private record Assignment(UUID orderId, UUID driverId, String status, OffsetDateTime assignedAt) {}
    record Order(String status, UUID customerId, UUID assignmentId, UUID driverId, double pickupLatitude,
                         double pickupLongitude, double deliveryLatitude, double deliveryLongitude,
                         OffsetDateTime createdAt) {}

    record ActiveAssignment(UUID assignmentId, UUID orderId, UUID driverId, OffsetDateTime assignedAt) {}
    record AcceptedArrival(UUID customerId, TripSummary summary) {}

    ActiveAssignment[] activeAssignments() {
        return activeAssignments(serviceToken());
    }

    private ActiveAssignment[] activeAssignments(String token) {
        return java.util.Objects.requireNonNull(fleet.get().uri("/internal/v1/assignments/active-simulated")
                .headers(h -> h.setBearerAuth(token)).retrieve().body(ActiveAssignment[].class));
    }

    record Recovery(UUID assignmentId, UUID orderId, UUID driverId, OffsetDateTime assignedAt,
                    double pickupLatitude, double pickupLongitude, double deliveryLatitude,
                    double deliveryLongitude, boolean pickedUp) {}

    Recovery recovery(UUID id, boolean pickedUp) {
        String token = serviceToken();
        for (var active : activeAssignments(token)) {
            if (!id.equals(active.assignmentId())) continue;
            var order = orders.get().uri("/internal/v1/orders/{id}", active.orderId())
                    .headers(h -> h.setBearerAuth(token)).retrieve().body(Order.class);
            return match(active, order, pickedUp);
        }
        return null;
    }

    static Recovery match(ActiveAssignment active, Order order, boolean pickedUp) {
        if (order == null || order.customerId() == null
                || !active.assignmentId().equals(order.assignmentId())
                || !active.driverId().equals(order.driverId())
                || !(pickedUp ? "IN_TRANSIT" : "ASSIGNED").equals(order.status())) return null;
        return new Recovery(active.assignmentId(), active.orderId(), active.driverId(), active.assignedAt(),
                order.pickupLatitude(), order.pickupLongitude(), order.deliveryLatitude(),
                order.deliveryLongitude(), pickedUp);
    }

    private String serviceToken() {
        return auth.post().uri("/internal/v1/tracking-token").header("X-Tracking-Key", secret)
                .retrieve().body(Token.class).accessToken();
    }

    AcceptedArrival validate(TripMessage event, boolean pickup) {
        String token = serviceToken();
        var assignment = fleet.get().uri("/internal/v1/assignments/{id}", event.assignmentId())
                .headers(h -> h.setBearerAuth(token)).retrieve().body(Assignment.class);
        if (!event.orderId().equals(assignment.orderId()) || !event.driverId().equals(assignment.driverId())
                || !"ACTIVE".equals(assignment.status()) || event.reachedAt().isBefore(assignment.assignedAt().toInstant()))
            throw new IllegalArgumentException("Inactive or mismatched assignment");

        var order = orders.get().uri("/internal/v1/orders/{id}", event.orderId())
                .headers(h -> h.setBearerAuth(token)).retrieve().body(Order.class);
        if (!(pickup ? "ASSIGNED" : "IN_TRANSIT").equals(order.status()))
            throw new IllegalStateException("Waiting for Order projection");
        if (!event.assignmentId().equals(order.assignmentId()) || !event.driverId().equals(order.driverId()))
            throw new IllegalArgumentException("Wrong order assignment");
        double lat = pickup ? order.pickupLatitude() : order.deliveryLatitude();
        double lon = pickup ? order.pickupLongitude() : order.deliveryLongitude();
        if (distance(lat, lon, event.latitude().doubleValue(), event.longitude().doubleValue()) > 101)
            throw new IllegalArgumentException("Arrival outside road snap tolerance");
        return new AcceptedArrival(java.util.Objects.requireNonNull(order.customerId()),
                new TripSummary(order.createdAt(), assignment.assignedAt(), order.pickupLatitude(),
                order.pickupLongitude(), order.deliveryLatitude(), order.deliveryLongitude()));
    }

    static double distance(double lat, double lon, double otherLat, double otherLon) {
        double a = Math.pow(Math.sin(Math.toRadians(otherLat - lat) / 2), 2)
                + Math.cos(Math.toRadians(lat)) * Math.cos(Math.toRadians(otherLat))
                * Math.pow(Math.sin(Math.toRadians(otherLon - lon) / 2), 2);
        return 12742000 * Math.asin(Math.sqrt(Math.min(1, a)));
    }
}
