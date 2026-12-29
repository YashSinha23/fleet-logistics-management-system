package com.logisticfleet.orderservice.location;

import org.springframework.http.HttpStatus;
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
        if (jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (!budget.acquire(jwt.getSubject(), Instant.now())) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        try {
            // Use the rectangle to narrow the provider search, then check the actual borough locally.
            String body = client.get(GeoapifyClient.Operation.AUTOCOMPLETE, Map.of(
                    "text", query, "limit", Integer.toString(LIMIT), "lang", "en",
                    "filter", "rect:-74.05,40.68,-73.90,40.89"));
            return suggestions(json.readTree(body).path("results"));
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
                double latitude = Math.round(lat * 1_000_000) / 1_000_000.0;
                double longitude = Math.round(lon * 1_000_000) / 1_000_000.0;
                if (Manhattan.covers(latitude, longitude)) {
                    matches.add(new Suggestion(address, latitude, longitude));
                }
            }
            if (matches.size() == LIMIT) break;
        }
        return List.copyOf(matches);
    }
}
