package com.logisticfleet.simulationservice;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.springframework.http.HttpStatus.*;

@Component
class OsrmClient {
    private final RestClient http;
    private final double limit;

    OsrmClient(@Value("${osrm.base-url}") String url, @Value("${osrm.max-snap-meters}") double limit) {
        if (!Double.isFinite(limit) || limit <= 0) throw new IllegalArgumentException("Invalid snap limit");
        this.limit = limit;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(5000);
        http = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    record Snap(Point location, double distanceMeters) {}
    record Leg(double distanceMeters, double durationSeconds, List<Point> geometry) {}
    record Plan(Snap driverStart, Snap pickup, Snap delivery, Leg toPickup, Leg toDelivery) {}

    private record Reply(String code, List<Waypoint> waypoints, List<Route> routes) {}
    private record Waypoint(List<Double> location, Double distance) {}
    private record Route(List<Metrics> legs, Geometry geometry) {}
    private record Metrics(Double distance, Double duration) {}
    private record Geometry(String type, List<List<Double>> coordinates) {}

    Snap snap(Point input) {
        return waypoint(fetch("/nearest/v1/driving/" + input.osrm() + "?number=1", 1).waypoints.getFirst());
    }

    Plan route(Point start, Point pickup, Point delivery) {
        var reply = fetch("/route/v1/driving/" + start.osrm() + ";" + pickup.osrm() + ";"
                + delivery.osrm() + "?overview=full&geometries=geojson", 3);
        var from = waypoint(reply.waypoints.getFirst());
        var via = waypoint(reply.waypoints.get(1));
        var to = waypoint(reply.waypoints.getLast());
        var points = geometry(reply, 2, from, to);
        var route = reply.routes.getFirst();
        // OSRM may repeat a waypoint when a driver is already at the stop.
        if (from.location.equals(via.location) && stationary(route.legs.getFirst())) {
            return new Plan(from, via, to, new Leg(0, 0, List.of(via.location)),
                    leg(route.legs.getLast(), points));
        }
        if (to.location.equals(via.location) && stationary(route.legs.getLast())) {
            return new Plan(from, via, to, leg(route.legs.getFirst(), points),
                    new Leg(0, 0, List.of(via.location)));
        }
        // A loop can visit pickup more than once. Reject ambiguous leg boundaries.
        int split = points.indexOf(via.location);
        require(split > 0 && split < points.size() - 1 && split == points.lastIndexOf(via.location));
        return new Plan(from, via, to, leg(route.legs.getFirst(), points.subList(0, split + 1)),
                leg(route.legs.getLast(), points.subList(split, points.size())));
    }

    Leg roamingLeg(Point start, Point destination) {
        var reply = fetch("/route/v1/driving/" + start.osrm() + ";" + destination.osrm()
                + "?overview=full&geometries=geojson", 2);
        var from = waypoint(reply.waypoints.getFirst());
        var to = waypoint(reply.waypoints.getLast());
        var points = geometry(reply, 1, from, to);
        return leg(reply.routes.getFirst().legs.getFirst(), points);
    }

    private static List<Point> geometry(Reply reply, int count, Snap from, Snap to) {
        require(reply.routes != null && !reply.routes.isEmpty());
        var route = reply.routes.getFirst();
        require(route != null && route.legs != null && route.legs.size() == count);
        var shape = route.geometry;
        require(shape != null && "LineString".equals(shape.type) && shape.coordinates != null);
        var points = shape.coordinates.stream().map(OsrmClient::point).toList();
        require(!points.isEmpty() && points.getFirst().equals(from.location)
                && points.getLast().equals(to.location));
        return points;
    }

    private static boolean stationary(Metrics metrics) {
        return metrics != null && Double.valueOf(0).equals(metrics.distance)
                && Double.valueOf(0).equals(metrics.duration);
    }

    private static Leg leg(Metrics metrics, List<Point> points) {
        require(points.size() >= 2 && metrics != null && positive(metrics.distance) && positive(metrics.duration));
        return new Leg(metrics.distance, metrics.duration, points);
    }

    private static boolean positive(Double value) {
        return value != null && Double.isFinite(value) && value > 0;
    }

    private Snap waypoint(Waypoint waypoint) {
        require(waypoint != null && waypoint.distance != null && Double.isFinite(waypoint.distance)
                && waypoint.distance >= 0);
        if (waypoint.distance > limit) throw new ResponseStatusException(UNPROCESSABLE_CONTENT);
        return new Snap(point(waypoint.location), waypoint.distance);
    }

    private static Point point(List<Double> pair) {
        require(pair != null && pair.size() == 2);
        try {
            return new Point(pair.getLast(), pair.getFirst());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(BAD_GATEWAY, "Invalid OSRM coordinates", ex);
        }
    }

    private Reply fetch(String path, int count) {
        try {
            var reply = http.get().uri(path).retrieve().onStatus(status -> status.value() == 400,
                    (request, response) -> { /* OSRM sends NoRoute and NoSegment as JSON with HTTP 400. */ })
                    .body(Reply.class);
            require(reply != null);
            if ("NoRoute".equals(reply.code) || "NoSegment".equals(reply.code)) {
                throw new ResponseStatusException(UNPROCESSABLE_CONTENT);
            }
            require("Ok".equals(reply.code) && reply.waypoints != null && reply.waypoints.size() == count);
            return reply;
        } catch (ResourceAccessException ex) {
            throw new ResponseStatusException(SERVICE_UNAVAILABLE, "OSRM unavailable", ex);
        } catch (RestClientException ex) {
            throw new ResponseStatusException(BAD_GATEWAY, "OSRM request failed", ex);
        }
    }

    private static void require(boolean valid) {
        if (!valid) throw new ResponseStatusException(BAD_GATEWAY, "Invalid OSRM response");
    }
}
