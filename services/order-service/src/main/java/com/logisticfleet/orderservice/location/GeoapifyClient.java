package com.logisticfleet.orderservice.location;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

@Component
final class GeoapifyClient implements AutoCloseable {
    enum Operation { AUTOCOMPLETE, REVERSE }

    static final class Unavailable extends RuntimeException {
        Unavailable() {
            // Provider errors and request URLs can contain the key and customer address.
            super("Address lookup is unavailable");
        }
    }

    private final URI base;
    private final String key;
    private final HttpClient client;
    private final Duration timeout;

    @Autowired
    GeoapifyClient(@Value("${fleet.geoapify.api-key}") String key,
                   @Value("${fleet.geoapify.connect-timeout-ms}") String connectMs,
                   @Value("${fleet.geoapify.request-timeout-ms}") String requestMs) {
        this(URI.create("https://api.geoapify.com/v1/geocode/"), key, connectMs, requestMs);
    }

    GeoapifyClient(URI base, String key, String connectMs, String requestMs) {
        this.base = base;
        this.key = key.strip();
        Duration connect = duration(connectMs);
        timeout = duration(requestMs);
        client = this.key.isEmpty() || connect == null || timeout == null ? null
                : HttpClient.newBuilder().connectTimeout(connect)
                        .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    private static Duration duration(String value) {
        try {
            int ms = Integer.parseInt(value.strip());
            return ms > 0 && ms <= 30000 ? Duration.ofMillis(ms) : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    String get(Operation operation, Map<String, String> parameters) {
        if (client == null) throw new Unavailable();
        var uri = UriComponentsBuilder.fromUri(base)
                .pathSegment(switch (operation) {
                    case AUTOCOMPLETE -> "autocomplete";
                    case REVERSE -> "reverse";
                });
        var values = new HashMap<>(parameters);
        values.keySet().forEach(name -> uri.queryParam(name, "{" + name + "}"));
        values.put("apiKey", key);
        URI target = uri.queryParam("format", "json").queryParam("apiKey", "{apiKey}")
                .encode().buildAndExpand(values).toUri();
        var request = HttpRequest.newBuilder(target).timeout(timeout).GET().build();
        try {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200 && !response.body().isBlank()) {
                return response.body();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException ignored) {
            // Return the same sanitized failure for transport and provider errors.
        }
        throw new Unavailable();
    }

    @Override
    public void close() {
        if (client != null) client.close();
    }
}
