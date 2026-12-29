package com.logisticfleet.orderservice.location;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static com.logisticfleet.orderservice.location.GeoapifyClient.Operation.AUTOCOMPLETE;
import static org.junit.jupiter.api.Assertions.*;

class GeoapifyClientTest {
    private HttpServer server;
    private URI base;
    private final AtomicInteger calls = new AtomicInteger();
    private volatile URI received;
    private volatile int status = 200;
    private volatile String body = "{}";
    private volatile boolean slow;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/geocode/");
        server.createContext("/", exchange -> {
            try (exchange) {
                received = exchange.getRequestURI();
                calls.incrementAndGet();
                if (slow) {
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                }
                if (status == 302) exchange.getResponseHeaders().add("Location", "/redirected");
                byte[] data = body.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(status, data.length);
                exchange.getResponseBody().write(data);
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void encodesAddressAndKeyWithoutMakingStartupCalls() {
        var client = new GeoapifyClient(base, " fake+key ", "1500", "3000");
        assertEquals(0, calls.get());
        assertEquals("{}", client.get(AUTOCOMPLETE, Map.of("text", "A & B+1")));
        assertEquals("/v1/geocode/autocomplete?text=A%20%26%20B%2B1&format=json&apiKey=fake%2Bkey",
                received.toString());
    }

    @Test
    void missingKeyDisablesOnlyLookups() {
        var client = new GeoapifyClient(base, "  ", "1500", "3000");
        assertThrows(GeoapifyClient.Unavailable.class, () -> client.get(AUTOCOMPLETE, Map.of()));
        assertEquals(0, calls.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "bad", "0", "-1", "30001"})
    void invalidTimeoutDisablesLookups(String invalid) {
        for (var client : new GeoapifyClient[]{
                new GeoapifyClient(base, "fake", invalid, "3000"),
                new GeoapifyClient(base, "fake", "1500", invalid)}) {
            assertThrows(GeoapifyClient.Unavailable.class, () -> client.get(AUTOCOMPLETE, Map.of()));
        }
        assertEquals(0, calls.get());
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 302, 401, 403, 429, 503})
    void sanitizesFailuresWithoutRetryOrRedirect(int code) {
        status = code;
        body = code == 200 ? " " : "secret-key and private address";
        var client = new GeoapifyClient(base, "secret-key", "1500", "3000");
        var error = assertThrows(GeoapifyClient.Unavailable.class,
                () -> client.get(AUTOCOMPLETE, Map.of("text", "private address")));
        assertEquals("Address lookup is unavailable", error.getMessage());
        assertNull(error.getCause());
        assertEquals(1, calls.get());
    }

    @Test
    void timesOutOnSlowProvider() {
        slow = true;
        var client = new GeoapifyClient(base, "fake", "1500", "100");
        assertThrows(GeoapifyClient.Unavailable.class, () -> client.get(AUTOCOMPLETE, Map.of()));
    }

    @Test
    void reverseUsesProviderPathAndServerKey() {
        try (var client = new GeoapifyClient(base, "fake", "1500", "3000")) {
            assertEquals("{}", client.get(GeoapifyClient.Operation.REVERSE,
                    Map.of("lat", "40.7484", "lon", "-73.9857")));
            assertEquals("/v1/geocode/reverse", received.getPath());
            assertEquals(java.util.Set.of("lat=40.7484", "lon=-73.9857", "format=json", "apiKey=fake"),
                    java.util.Set.of(received.getQuery().split("&")));
        }
    }
}
