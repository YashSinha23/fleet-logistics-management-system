package com.logisticfleet.orderservice.location;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

@RestController
class AutocompleteController {
    private static final int LIMIT = 5;
    private final LookupBudget budget = new LookupBudget();
    private final GeoapifyClient client;
    private final JsonMapper json;

    AutocompleteController(GeoapifyClient client, JsonMapper json) {
        this.client = client;
        this.json = json;
    }

    record Suggestion(String address, double latitude, double longitude) {}

    @GetMapping("/api/v1/orders/locations/autocomplete")
    List<Suggestion> autocomplete(@AuthenticationPrincipal Jwt jwt, @RequestParam String text) {
        String query = text.strip();
        if (query.length() < 3 || query.length() > 150 || query.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return lookup(jwt, GeoapifyClient.Operation.AUTOCOMPLETE, Map.of(
                "text", query, "limit", Integer.toString(LIMIT), "lang", "en",
                "filter", "rect:-74.05,40.68,-73.90,40.89"));
    }

    @GetMapping("/api/v1/orders/locations/reverse")
    Suggestion reverse(@AuthenticationPrincipal Jwt jwt, @RequestParam double latitude,
                       @RequestParam double longitude) {
        if (!Double.isFinite(latitude) || !Double.isFinite(longitude)
                || Math.abs(latitude) > 90 || Math.abs(longitude) > 180) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        double lat = rounded(latitude);
        double lon = rounded(longitude);
        if (!Manhattan.covers(latitude, longitude) || !Manhattan.covers(lat, lon)) {
            throw new OutsideManhattan();
        }
        var matches = lookup(jwt, GeoapifyClient.Operation.REVERSE, Map.of(
                "lat", Double.toString(lat), "lon", Double.toString(lon), "lang", "en", "limit", "1"));
        if (matches.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        // The provider's nearby address labels the pin. Its centroid must not move the pin.
        return new Suggestion(matches.getFirst().address(), lat, lon);
    }

    static final class OutsideManhattan extends RuntimeException {}

    @ExceptionHandler(OutsideManhattan.class)
    ProblemDetail outsideManhattan() {
        var error = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Choose a location in Manhattan.");
        error.setProperty("code", "OUTSIDE_MANHATTAN");
        return error;
    }

    private static double rounded(double coordinate) {
        return Math.round(coordinate * 1_000_000) / 1_000_000.0;
    }

    private List<Suggestion> lookup(Jwt jwt, GeoapifyClient.Operation operation, Map<String, String> params) {
        if (jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (!budget.acquire(jwt.getSubject(), Instant.now())) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        try {
            return suggestions(json.readTree(client.get(operation, params)).path("results"));
        } catch (GeoapifyClient.Unavailable | JacksonException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    static List<Suggestion> suggestions(JsonNode results) {
        if (!results.isArray()) throw new GeoapifyClient.Unavailable();
        var matches = new LinkedHashSet<Suggestion>();
        for (var row : results) {
            if (!row.path("formatted").isString() || !row.path("lat").isNumber()
                    || !row.path("lon").isNumber()) continue;
            String address = row.path("formatted").stringValue().strip();
            double lat = row.path("lat").doubleValue();
            double lon = row.path("lon").doubleValue();
            if (!address.isEmpty() && Manhattan.covers(lat, lon)) {
                double latitude = rounded(lat);
                double longitude = rounded(lon);
                if (Manhattan.covers(latitude, longitude)) {
                    matches.add(new Suggestion(address, latitude, longitude));
                }
            }
            if (matches.size() == LIMIT) break;
        }
        return List.copyOf(matches);
    }
}
