package com.logisticfleet.fleetassignmentservice.driver;

import com.logisticfleet.fleetassignmentservice.assignment.AssignmentRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController
public class DriverCandidateController {
    private final RestClient orders;
    private final DriverRankingService ranking;
    private final AssignmentRepository assignments;
    private final UUID markerSalt = UUID.randomUUID();

    public DriverCandidateController(@Value("${ORDER_SERVICE_URL:http://127.0.0.1:8080}") String orderUrl,
                                     DriverRankingService ranking, AssignmentRepository assignments) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1500);
        factory.setReadTimeout(2500);
        this.orders = RestClient.builder().baseUrl(orderUrl).requestFactory(factory).build();
        this.ranking = ranking;
        this.assignments = assignments;
    }

    @GetMapping("/api/v1/orders/{orderId}/driver-candidates")
    public ResponseEntity<Search> candidates(@PathVariable UUID orderId, @AuthenticationPrincipal Jwt jwt) {
        // Order enforces ownership and supplies the pickup. Never accept a caller-selected map center.
        OrderView order;
        try {
            order = orders.get().uri("/api/v1/orders/{id}", orderId)
                    .headers(headers -> headers.setBearerAuth(jwt.getTokenValue()))
                    .retrieve().body(OrderView.class);
        } catch (HttpClientErrorException.NotFound e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
        if (order == null || !orderId.equals(order.id()) || order.pickup() == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
        if (!"PENDING".equals(order.status()) || assignments.isCancelled(orderId)
                || assignments.findActiveByOrderId(orderId).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        var markers = ranking.rankDrivers(order.pickup().latitude(), order.pickup().longitude(),
                        OffsetDateTime.now()).stream()
                .map(driver -> new Marker(markerId(orderId, driver.driverId()),
                        rounded(driver.latitude()), rounded(driver.longitude())))
                .toList();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                new Search("SEARCHING", DriverRankingService.MAX_PICKUP_DISTANCE_KM, markers.size(), markers));
    }

    private UUID markerId(UUID orderId, UUID driverId) {
        return UUID.nameUUIDFromBytes((markerSalt + ":" + orderId + ":" + driverId)
                .getBytes(StandardCharsets.UTF_8));
    }

    private static double rounded(double coordinate) {
        return Math.round(coordinate * 1000) / 1000.0;
    }

    record OrderView(UUID id, String status, Point pickup) {}
    record Point(double latitude, double longitude) {}
    record Search(String status, double searchRadiusKm, int candidateCount, List<Marker> candidates) {}
    record Marker(UUID markerId, double latitude, double longitude) {}
}
