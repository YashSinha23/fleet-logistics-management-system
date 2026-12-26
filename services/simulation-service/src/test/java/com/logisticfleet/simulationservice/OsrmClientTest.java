package com.logisticfleet.simulationservice;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.web.server.ResponseStatusException;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class OsrmClientTest {
    private static final String OK = """
            {"code":"Ok","waypoints":[{"location":[-74,40],"distance":1},
            {"location":[-73,41],"distance":2},{"location":[-72,42],"distance":3}],
            "routes":[{"legs":[{"distance":10,"duration":4},{"distance":18,"duration":7}],
            "geometry":{"type":"LineString","coordinates":[[-74,40],[-73,41],[-72,42]]}}]}
            """;
    private final Point start = new Point(40., -74.);
    private final Point pickup = new Point(41., -73.);
    private final Point end = new Point(42., -72.);
    private HttpServer server;
    private OsrmClient client;

    @BeforeEach
    void setup() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        client = new OsrmClient("http://127.0.0.1:" + server.getAddress().getPort(), 100);
        server.start();
    }

    @AfterEach
    void close() {
        server.stop(0);
    }

    private void respond(String path, int status, String body) {
        server.createContext(path, exchange -> {
            try (exchange) {
                var data = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, data.length);
                exchange.getResponseBody().write(data);
            }
        });
    }

    @Test
    void readsSingleRoamingLegInLongitudeFirstOrder() {
        respond("/route/v1/driving/-74.0,40.0;-73.0,41.0", 200, """
                {"code":"Ok","waypoints":[{"location":[-74,40],"distance":1},
                {"location":[-73,41],"distance":2}],"routes":[{"legs":[{"distance":10,"duration":4}],
                "geometry":{"type":"LineString","coordinates":[[-74,40],[-73,41]]}}]}
                """);
        var road = client.roamingLeg(start, pickup);
        assertEquals(4, road.durationSeconds());
        assertEquals(start, road.geometry().getFirst());
        assertEquals(pickup, road.geometry().getLast());
    }

    @Test
    void splitsAtPickup() {
        respond("/route/v1/driving/-74.0,40.0;-73.0,41.0;-72.0,42.0", 200, OK);
        var plan = client.route(start, pickup, end);
        assertEquals(pickup, plan.toPickup().geometry().getLast());
        assertEquals(pickup, plan.toDelivery().geometry().getFirst());
        assertEquals(7, plan.toDelivery().durationSeconds());
    }

    @Test
    void rejectsFarSnap() {
        respond("/nearest/v1/driving/-74.0,40.0", 200,
                """
                {"code":"Ok","waypoints":[{"location":[-74,40],"distance":101}]}
                """);
        assertEquals(422, assertThrows(ResponseStatusException.class, () -> client.snap(start))
                .getStatusCode().value());
    }

    @Test
    void rejectsMissingPickup() {
        respond("/", 200, OK.replace("],[-73,41]", ""));
        assertEquals(502, assertThrows(ResponseStatusException.class, () -> client.route(start, pickup, end))
                .getStatusCode().value());
    }

    @Test
    void unavailableRoute() {
        respond("/", 400, """
                {"code":"NoRoute"}
                """);
        assertEquals(422, assertThrows(ResponseStatusException.class, () -> client.route(start, pickup, end))
                .getStatusCode().value());
    }
}
