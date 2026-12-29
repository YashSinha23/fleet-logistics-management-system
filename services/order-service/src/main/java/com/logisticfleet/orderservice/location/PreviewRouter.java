package com.logisticfleet.orderservice.location;

import com.logisticfleet.orderservice.eta.DeliveryEta;
import com.logisticfleet.orderservice.eta.EtaProperties;
import com.logisticfleet.orderservice.location.RoutePreviewController.Point;
import com.logisticfleet.orderservice.location.RoutePreviewController.PreviewFailure;
import com.logisticfleet.orderservice.pricing.PricingProperties;
import com.logisticfleet.orderservice.pricing.RoadCharge;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

import static org.springframework.http.HttpStatus.*;

@Component
class PreviewRouter {
    record Preview(double distanceMeters, double durationSeconds, Geometry geometry) {
        DeliveryEta initialEta(EtaProperties timing) {
            return DeliveryEta.estimate(durationSeconds, timing);
        }

        RoadCharge charge(PricingProperties rates) {
            return RoadCharge.calculate(distanceMeters, rates);
        }
    }
    record Geometry(String type, JsonNode coordinates) {}

    private final RestClient http;
    private final double snapLimit;

    PreviewRouter(@Value("${osrm.base-url}") String url, @Value("${osrm.max-snap-meters}") double limit) {
        if (!Double.isFinite(limit) || limit <= 0) throw new IllegalArgumentException("Invalid snap limit");
        snapLimit = limit;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(5000);
        http = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    Preview route(Point pickup, Point delivery) {
        pickup.validate("pickup");
        delivery.validate("delivery");
        if (pickup.latitude().compareTo(delivery.latitude()) == 0
                && pickup.longitude().compareTo(delivery.longitude()) == 0) {
            throw new PreviewFailure(BAD_REQUEST, "IDENTICAL_STOPS", null);
        }
        JsonNode reply;
        try {
            reply = http.get().uri("/route/v1/driving/" + pickup.osrm() + ";" + delivery.osrm()
                    + "?overview=full&geometries=geojson").retrieve().body(JsonNode.class);
        } catch (RestClientResponseException failure) {
            if (failure.getStatusCode().value() == 400) {
                try {
                    checkCode(failure.getResponseBodyAs(JsonNode.class));
                } catch (RestClientException ignored) {
                    // Never return the provider response or request URL to the customer.
                }
            }
            throw unavailable();
        } catch (RestClientException failure) {
            throw unavailable();
        }
        checkCode(reply);
        var waypoints = reply.path("waypoints");
        if (!waypoints.isArray() || waypoints.size() != 2) throw unavailable();
        var start = snap(waypoints.get(0), "pickup");
        var end = snap(waypoints.get(1), "delivery");
        if (start.equals(end)) throw noRoute();

        var route = reply.path("routes").path(0);
        double distance = metric(route.path("distance"));
        double duration = metric(route.path("duration"));
        if (distance == 0 || duration == 0) throw noRoute();
        var geometry = route.path("geometry");
        var points = geometry.path("coordinates");
        if (!"LineString".equals(geometry.path("type").asString(""))
                || !points.isArray() || points.size() < 2) throw unavailable();
        for (var point : points) validatePoint(point);
        if (!points.get(0).equals(start) || !points.get(points.size() - 1).equals(end)) throw unavailable();
        return new Preview(distance, duration, new Geometry("LineString", points));
    }

    private JsonNode snap(JsonNode waypoint, String stop) {
        var point = waypoint.path("location");
        validatePoint(point);
        if (metric(waypoint.path("distance")) > snapLimit
                || !Manhattan.covers(point.get(1).doubleValue(), point.get(0).doubleValue())) {
            throw new PreviewFailure(UNPROCESSABLE_CONTENT, "UNREACHABLE_STOP", stop);
        }
        return point;
    }

    private static void validatePoint(JsonNode point) {
        if (!point.isArray() || point.size() != 2 || !point.get(0).isNumber() || !point.get(1).isNumber()
                || !(Math.abs(point.get(0).doubleValue()) <= 180)
                || !(Math.abs(point.get(1).doubleValue()) <= 90)) throw unavailable();
    }

    private static double metric(JsonNode value) {
        if (!value.isNumber() || !Double.isFinite(value.doubleValue()) || value.doubleValue() < 0) {
            throw unavailable();
        }
        return value.doubleValue();
    }

    private static void checkCode(JsonNode reply) {
        if (reply == null) throw unavailable();
        String code = reply.path("code").asString("");
        if ("NoRoute".equals(code) || "NoSegment".equals(code)) throw noRoute();
        if (!"Ok".equals(code)) throw unavailable();
    }

    private static PreviewFailure unavailable() {
        return new PreviewFailure(SERVICE_UNAVAILABLE, "ROUTING_UNAVAILABLE", null);
    }

    private static PreviewFailure noRoute() {
        return new PreviewFailure(UNPROCESSABLE_CONTENT, "NO_ROUTE", null);
    }
}
