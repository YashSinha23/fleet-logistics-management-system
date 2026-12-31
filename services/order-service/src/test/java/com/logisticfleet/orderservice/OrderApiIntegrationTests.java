package com.logisticfleet.orderservice;

import com.logisticfleet.orderservice.order.Order;
import com.logisticfleet.orderservice.order.OrderRepository;
import com.sun.net.httpserver.HttpContext;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"fleet.pricing.base-fee-cents=500", "fleet.pricing.rate-cents-per-mile=200",
        "fleet.eta.assignment-max-seconds=180", "fleet.eta.pickup-travel-min-seconds=120",
        "fleet.eta.pickup-travel-max-seconds=360", "fleet.eta.pickup-wait-min-seconds=30",
        "fleet.eta.pickup-wait-max-seconds=90", "fleet.eta.pickup-delay-max-seconds=60",
        "fleet.eta.delivery-delay-max-seconds=90"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class OrderApiIntegrationTests {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private OrderRepository orders;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void onlyOwnerCanReadAndCancelTheirOrder() throws Exception {
        UUID owner = UUID.randomUUID();
        String ownerAuth = customerAuth("owner-test-token", owner);
        String otherAuth = customerAuth("other-test-token", UUID.randomUUID());
        Order order = createOrder(owner);
        String url = "/api/v1/orders/" + order.id();

        mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, ownerAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));

        mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, otherAuth))
                .andExpect(status().isNotFound());

        mvc.perform(get("/api/v1/orders").header(HttpHeaders.AUTHORIZATION, otherAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mvc.perform(post(url + "/cancel").header(HttpHeaders.AUTHORIZATION, otherAuth))
                .andExpect(status().isNotFound());
        assertEquals(Order.Status.PENDING,
                orders.findForCustomer(order.id(), owner).orElseThrow().status());
        assertEquals(0L, cancellationEvents(order.id()));

        mvc.perform(post(url + "/cancel").header(HttpHeaders.AUTHORIZATION, ownerAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mvc.perform(post(url + "/cancel").header(HttpHeaders.AUTHORIZATION, ownerAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(order.id().toString()))
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertEquals(Order.Status.CANCELLED,
                orders.findForCustomer(order.id(), owner).orElseThrow().status());
        assertEquals(1L, cancellationEvents(order.id()));
        assertEquals(order.id().toString(), jdbc.sql("""
                SELECT payload ->> 'orderId'
                FROM order_outbox
                WHERE order_id = :id AND topic = 'orders.events.v1'
                  AND published_at IS NULL AND payload ->> 'eventType' = 'OrderCancelled'
                  AND payload ->> 'schemaVersion' = '1'
                  AND payload ->> 'cancelledAt' = payload ->> 'occurredAt'
                """).param("id", order.id()).query(String.class).single());
    }

    @Test
    void ownerCannotCancelAnAssignedOrder() throws Exception {
        UUID owner = UUID.randomUUID();
        String ownerAuth = customerAuth("assigned-order-test-token", owner);
        Order order = createOrder(owner);

        jdbc.sql("UPDATE orders SET status = 'ASSIGNED' WHERE id = :id")
                .param("id", order.id())
                .update();

        mvc.perform(post("/api/v1/orders/{id}/cancel", order.id())
                        .header(HttpHeaders.AUTHORIZATION, ownerAuth))
                .andExpect(status().isConflict());

        assertEquals(Order.Status.ASSIGNED,
                orders.findForCustomer(order.id(), owner).orElseThrow().status());
        assertEquals(0L, cancellationEvents(order.id()));
    }

    private long cancellationEvents(UUID orderId) {
        return jdbc.sql("""
                SELECT COUNT(*) FROM order_outbox
                WHERE order_id = :id AND payload ->> 'eventType' = 'OrderCancelled'
                """).param("id", orderId).query(Long.class).single();
    }

    private static HttpServer auth;
    private HttpContext profile;
    private HttpContext routing;
    @Autowired JsonMapper json;

    private void bookingRoute() {
        routing = auth.createContext("/route/v1/driving/", exchange -> {
            try (exchange) {
                respond(exchange, """
                        {"code":"Ok","waypoints":[{"distance":0,"location":[-73.984,40.753]},
                        {"distance":0,"location":[-73.995,40.745]}],
                        "routes":[{"distance":1467.9,"duration":183.7,"geometry":{"type":"LineString",
                        "coordinates":[[-73.984,40.753],[-73.995,40.745]]}}]}
                        """);
            }
        });
    }

    @AfterEach
    void clearFixtures() {
        if (profile != null) auth.removeContext(profile);
        if (routing != null) auth.removeContext(routing);
    }

    @DynamicPropertySource
    static void profileServer(DynamicPropertyRegistry registry) throws IOException {
        auth = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        auth.start();
        registry.add("osrm.base-url", () -> "http://127.0.0.1:" + auth.getAddress().getPort());
        registry.add("AUTH_SERVICE_URL", () -> "http://127.0.0.1:" + auth.getAddress().getPort());
    }

    @AfterAll
    static void stopAuth() {
        if (auth != null) auth.stop(0);
    }

    @Test
    void profileCompletionUnlocksBookingWithTheSameToken() throws Exception {
        bookingRoute();
        UUID id = UUID.randomUUID();
        String bearer = customerAuth("legacy-customer", id);
        var responses = new java.util.concurrent.ConcurrentLinkedQueue<>(java.util.List.of(
                "{}", "{\"id\":\"" + UUID.randomUUID() + "\",\"profileComplete\":true}",
                "{\"id\":\"" + id + "\",\"profileComplete\":false}",
                "{\"id\":\"" + id + "\",\"profileComplete\":true}"));
        String complete = """
                {"id":"%s","profileComplete":true,"fullName":"Alex Rivera"}
                """.formatted(id);
        responses.add(complete);
        responses.add(complete);
        responses.add(complete);
        profile = auth.createContext("/api/v1/auth/me", exchange -> {
            try (exchange) {
                if (!bearer.equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    exchange.sendResponseHeaders(401, -1);
                    return;
                }
                byte[] bytes = responses.remove().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        String body = """
                {"pickup":{"address":"Midtown","latitude":40.753,"longitude":-73.984},
                 "delivery":{"address":"Chelsea","latitude":40.745,"longitude":-73.995}}
                """;
        var booking = post("/api/v1/orders").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType("application/json").content(body);
        mvc.perform(booking).andExpect(status().isServiceUnavailable());
        mvc.perform(booking).andExpect(status().isServiceUnavailable());
        mvc.perform(booking).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROFILE_INCOMPLETE"));
        mvc.perform(get("/api/v1/orders").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        // A complete flag without a usable sender name is an invalid Auth response.
        mvc.perform(booking).andExpect(status().isServiceUnavailable());
        for (String stop : java.util.List.of("pickup", "delivery")) {
            String outside = body.replace(stop.equals("pickup") ? "-73.984" : "-73.995", "-73.9485");
            mvc.perform(post("/api/v1/orders").header(HttpHeaders.AUTHORIZATION, bearer)
                            .contentType("application/json").content(outside))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("OUTSIDE_MANHATTAN"))
                    .andExpect(jsonPath("$.stop").value(stop));
        }
        assertEquals(0L, jdbc.sql("SELECT count(*) FROM orders WHERE customer_id = ?")
                .param(id).query(Long.class).single());
        mvc.perform(booking).andExpect(status().isCreated());
        assertEquals(1L, jdbc.sql("""
                SELECT count(*) FROM order_initial_quotes q JOIN orders o ON o.id = q.order_id
                WHERE o.customer_id = ? AND q.quoted_at = o.created_at AND q.distance_meters = 1467.9
                  AND q.drive_seconds = 183.7 AND q.eta_min_seconds = 334 AND q.eta_max_seconds = 964
                  AND q.total_cents = 682
                """).param(id).query(Long.class).single());
        assertEquals(1L, jdbc.sql("SELECT count(*) FROM orders WHERE customer_id = ?")
                .param(id).query(Long.class).single());
    }

    @Test
    void shuffledStopsSurviveRoutingOutageAndOnlyBookingWritesAnOrder() throws Exception {
        UUID owner = UUID.randomUUID();
        String bearer = customerAuth("shuffle-customer", owner);
        String ordersUrl = "/api/v1/orders";
        String pair = mvc.perform(get(ordersUrl + "/locations/shuffle").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        var stops = json.readTree(pair);
        var pickup = stops.get("pickup");
        var delivery = stops.get("delivery");
        String a = pickup.get("longitude") + "," + pickup.get("latitude");
        String b = delivery.get("longitude") + "," + delivery.get("latitude");
        var request = json.createObjectNode();
        for (String key : java.util.List.of("pickup", "delivery")) {
            var point = request.putObject(key);
            point.set("latitude", stops.get(key).get("latitude"));
            point.set("longitude", stops.get(key).get("longitude"));
        }
        var attempts = new java.util.concurrent.atomic.AtomicInteger();
        routing = auth.createContext("/route/v1/driving/", exchange -> {
            try (exchange) {
                if (attempts.incrementAndGet() == 1) {
                    exchange.sendResponseHeaders(503, -1);
                    return;
                }
                String response = """
                        {"code":"Ok","waypoints":[{"distance":0,"location":[%1$s]},{"distance":0,"location":[%2$s]}],
                         "routes":[{"distance":2150,"duration":420,"geometry":{"type":"LineString",
                         "coordinates":[[%1$s],[%2$s]]}}]}
                        """.formatted(a, b);
                respond(exchange, response);
            }
        });
        var preview = post(ordersUrl + "/locations/route-preview").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType("application/json").content(request.toString());
        mvc.perform(preview).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("ROUTING_UNAVAILABLE"));
        mvc.perform(preview).andExpect(status().isOk()).andExpect(jsonPath("$.distanceMeters").value(2150));
        assertEquals(2, attempts.get());
        mvc.perform(get(ordersUrl).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());

        profile = auth.createContext("/api/v1/auth/me", exchange -> {
            try (exchange) {
                respond(exchange, """
                        {"id":"%s","profileComplete":true,"fullName":"Alex Rivera"}
                        """.formatted(owner));
            }
        });
        mvc.perform(post(ordersUrl).header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType("application/json").content(pair))
                .andExpect(status().isCreated());
        assertEquals(3, attempts.get());
        mvc.perform(get(ordersUrl).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].pickup.address").value(pickup.get("address").asString()))
                .andExpect(jsonPath("$[0].delivery.address").value(delivery.get("address").asString()));
    }

    @Test
    void recipientSelectionUsesVerifiedSenderAndRejectsInvalidCombinations() throws Exception {
        bookingRoute();
        UUID owner = UUID.randomUUID();
        String bearer = customerAuth("recipient-customer", owner);
        profile = auth.createContext("/api/v1/auth/me", exchange -> {
            try (exchange) {
                respond(exchange, """
                        {"id":"%s","profileComplete":true,"fullName":"Alex Rivera"}
                        """.formatted(owner));
            }
        });
        String url = "/api/v1/orders";
        String body = """
                {"pickup":{"address":"Midtown","latitude":40.753,"longitude":-73.984},
                 "delivery":{"address":"Chelsea","latitude":40.745,"longitude":-73.995},
                 "senderFullName":"Untrusted"%s}
                """;
        for (String invalid : java.util.List.of("{}", "{\"type\":\"UNKNOWN\"}",
                "{\"type\":\"SELF\",\"fullName\":\"Wrong Name\"}", "{\"type\":\"OTHER\"}",
                "{\"type\":\"OTHER\",\"fullName\":\"  \"}",
                "{\"type\":\"OTHER\",\"fullName\":\"" + "x".repeat(151) + "\"}")) {
            mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, bearer).contentType("application/json")
                            .content(body.formatted(",\"recipient\":" + invalid)))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());

        for (String choice : java.util.List.of("", ",\"recipient\":{\"type\":\"SELF\"}",
                ",\"recipient\":{\"type\":\"OTHER\",\"fullName\":\"  Sam Lee  \"}")) {
            String result = mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, bearer)
                            .contentType("application/json").content(body.formatted(choice)))
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            UUID id = UUID.fromString(json.readTree(result).get("id").asString());
            var row = jdbc.sql("""
                    SELECT customer_id, sender_full_name, recipient_type, recipient_full_name
                    FROM orders JOIN order_delivery_details ON orders.id = order_id WHERE orders.id = ?
                    """).param(id).query().singleRow();
            assertEquals(owner, row.get("customer_id"));
            assertEquals("Alex Rivera", row.get("sender_full_name"));
            boolean other = choice.contains("OTHER");
            assertEquals(other ? "OTHER" : "SELF", row.get("recipient_type"));
            assertEquals(other ? "Sam Lee" : null, row.get("recipient_full_name"));
            assertEquals(0L, jdbc.sql("""
                    SELECT count(*) FROM order_outbox WHERE order_id = ?
                    AND (payload::text LIKE '%Alex Rivera%' OR payload::text LIKE '%Sam Lee%')
                    """).param(id).query(Long.class).single());
        }
    }

    @Test
    void stopDetailsStayWithTheirOwnStopAndOutOfResponsesAndEvents() throws Exception {
        bookingRoute();
        UUID owner = UUID.randomUUID();
        String bearer = customerAuth("stop-details", owner);
        profile = auth.createContext("/api/v1/auth/me", exchange -> {
            try (exchange) {
                respond(exchange, """
                        {"id":"%s","profileComplete":true,"fullName":"Alex Rivera"}
                        """.formatted(owner));
            }
        });
        var body = json.createObjectNode();
        var pickup = body.putObject("pickup").put("address", "Midtown")
                .put("latitude", 40.753).put("longitude", -73.984);
        var delivery = body.putObject("delivery").put("address", "Chelsea")
                .put("latitude", 40.745).put("longitude", -73.995);
        String url = "/api/v1/orders";
        for (var stop : java.util.List.of(pickup, delivery)) {
            for (String field : java.util.List.of("unit", "instructions")) {
                for (String invalid : java.util.List.of("x".repeat(field.equals("unit") ? 101 : 501),
                        "invalid" + (char) 0 + "text")) {
                    stop.put(field, invalid);
                    mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, bearer)
                                    .contentType("application/json").content(body.toString()))
                            .andExpect(status().isBadRequest())
                            .andExpect(jsonPath("$.code").value("INVALID_STOP_DETAILS"));
                    stop.remove(field);
                }
            }
        }
        mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());

        pickup.put("unit", "  Apt 4B ").put("instructions", "  Ring once\nWait here  ");
        delivery.put("unit", " Floor 12 ").put("instructions", " Use side door ");
        for (boolean all : new boolean[]{true, false}) {
            if (!all) {
                pickup.put("unit", "  ").put("instructions", "x".repeat(500));
                delivery.put("unit", "y".repeat(100)).putNull("instructions");
            }
            var result = mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, bearer)
                            .contentType("application/json").content(body.toString()))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.pickup.unit").doesNotExist())
                    .andExpect(jsonPath("$.delivery.instructions").doesNotExist())
                    .andReturn().getResponse().getContentAsString();
            UUID id = UUID.fromString(json.readTree(result).get("id").asString());
            var row = jdbc.sql("""
                    SELECT pickup_unit, delivery_unit, pickup_instructions, delivery_instructions,
                           payload::text AS event
                    FROM order_delivery_details JOIN order_outbox USING (order_id) WHERE order_id = ?
                    """).param(id).query().singleRow();
            assertEquals(all ? "Apt 4B" : null, row.get("pickup_unit"));
            assertEquals(all ? "Floor 12" : "y".repeat(100), row.get("delivery_unit"));
            assertEquals(all ? "Ring once\nWait here" : "x".repeat(500), row.get("pickup_instructions"));
            assertEquals(all ? "Use side door" : null, row.get("delivery_instructions"));
            for (String key : java.util.List.of("pickup", "delivery")) {
                var eventStop = json.readTree(row.get("event").toString()).get(key);
                assertEquals(2, eventStop.size());
                assertEquals(body.get(key).get("latitude").doubleValue(), eventStop.get("latitude").doubleValue());
                assertEquals(body.get(key).get("longitude").doubleValue(), eventStop.get("longitude").doubleValue());
            }
        }
    }

    private static final String QUOTE = "/api/v1/orders/quote";
    private static final String DRAFT = """
            {"pickup":{"address":" Midtown ","latitude":40.758,"longitude":-73.98,"unit":" 4B "},
             "delivery":{"address":"Chelsea","latitude":40.7484,"longitude":-73.9857,"instructions":" Ring once "},
             "recipient":{"type":"OTHER","fullName":" Sam Lee "},
             "senderFullName":"Fake","distanceMeters":1,"pricing":{"totalCents":1},"eta":{"minimumSeconds":1}}
            """;

    private void quoteProfile(UUID owner, boolean complete) {
        profile = auth.createContext("/api/v1/auth/me", exchange -> {
            try (exchange) {
                respond(exchange, """
                        {"id":"%s","profileComplete":%s,"fullName":"Alex Rivera"}
                        """.formatted(owner, complete));
            }
        });
    }

    private org.springframework.test.web.servlet.ResultActions quote(String bearer, String body) throws Exception {
        return mvc.perform(post(QUOTE).header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType("application/json").content(body));
    }

    @Test
    void quoteRequiresCustomerAndCompletedProfile() throws Exception {
        mvc.perform(post(QUOTE)).andExpect(status().isUnauthorized());
        for (String role : java.util.List.of("ADMIN", "DISPATCHER", "TRACKING_SERVICE")) {
            when(jwtDecoder.decode(role)).thenReturn(Jwt.withTokenValue(role).header("alg", "RS256")
                    .subject(UUID.randomUUID().toString()).claim("role", role).build());
            quote("Bearer " + role, DRAFT).andExpect(status().isForbidden());
        }
        UUID owner = UUID.randomUUID();
        quoteProfile(owner, false);
        quote(customerAuth("incomplete", owner), DRAFT).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROFILE_INCOMPLETE"));
    }

    @Test
    void customerCanReviewBothRecipientChoicesWithoutBookingOrTrustingClientTotals() throws Exception {
        UUID owner = UUID.randomUUID();
        String bearer = customerAuth("quote", owner);
        quoteProfile(owner, true);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        routing = auth.createContext("/route/v1/driving/", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                respond(exchange, """
                        {"code":"Ok","waypoints":[{"distance":8,"location":[-73.98,40.758]},
                        {"distance":30,"location":[-73.9857,40.7484]}],
                        "routes":[{"distance":1467.9,"duration":183.7,"geometry":{"type":"LineString",
                        "coordinates":[[-73.98,40.758],[-73.982,40.751],[-73.9857,40.7484]]}}]}
                        """);
            }
        });
        quote(bearer, DRAFT).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.senderFullName").value("Alex Rivera"))
                .andExpect(jsonPath("$.recipient.fullName").value("Sam Lee"))
                .andExpect(jsonPath("$.pickup.unit").value("4B"))
                .andExpect(jsonPath("$.delivery.instructions").value("Ring once"))
                .andExpect(jsonPath("$.distanceMeters").value(1467.9))
                .andExpect(jsonPath("$.durationSeconds").value(183.7))
                .andExpect(jsonPath("$.pricing.currency").value("USD"))
                .andExpect(jsonPath("$.pricing.baseFeeCents").value(500))
                .andExpect(jsonPath("$.pricing.rateCentsPerMile").value(200))
                .andExpect(jsonPath("$.pricing.distanceFeeCents").value(182))
                .andExpect(jsonPath("$.pricing.totalCents").value(682))
                .andExpect(jsonPath("$.eta.minimumSeconds").value(334))
                .andExpect(jsonPath("$.eta.maximumSeconds").value(964));
        assertEquals(1, calls.get());
        var self = json.readTree(DRAFT).deepCopy();
        ((tools.jackson.databind.node.ObjectNode) self).remove("recipient");
        quote(bearer, self.toString()).andExpect(status().isOk())
                .andExpect(jsonPath("$.recipient.type").value("SELF"))
                .andExpect(jsonPath("$.recipient.fullName").value("Alex Rivera"));
        assertEquals(2, calls.get());
        assertEquals(0L, jdbc.sql("SELECT count(*) FROM orders WHERE customer_id = ?")
                .param(owner).query(Long.class).single());
    }

    @Test
    void bookingIgnoresBrowserAmountsAndCancellationPreservesTheEstimateWithoutAnOutcome() throws Exception {
        UUID owner = UUID.randomUUID();
        String bearer = customerAuth("booking-history", owner);
        quoteProfile(owner, true);
        bookingRoute();
        mvc.perform(post("/api/v1/orders").header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType("application/json").content(DRAFT))
                .andExpect(status().isCreated());
        UUID id = jdbc.sql("SELECT id FROM orders WHERE customer_id = ?")
                .param(owner).query(UUID.class).single();
        mvc.perform(post("/api/v1/orders/{id}/cancel", id).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk());
        assertEquals(1L, jdbc.sql("""
                SELECT count(*) FROM order_eta_history h JOIN order_initial_quotes q USING (order_id)
                WHERE order_id = ? AND h.status = 'CANCELLED' AND q.total_cents = 682
                  AND h.eta_min_seconds = 334 AND h.eta_max_seconds = 964
                  AND h.pickup_accepted_at IS NULL AND h.observed_elapsed_seconds IS NULL
                """).param(id).query(Long.class).single());
    }

    @Test
    void invalidQuoteNeverFallsBackToACharge() throws Exception {
        UUID owner = UUID.randomUUID();
        String bearer = customerAuth("bad-quote", owner);
        quoteProfile(owner, true);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        routing = auth.createContext("/route/v1/driving/", exchange -> {
            try (exchange) {
                if (calls.incrementAndGet() == 1) respond(exchange, "{\"code\":\"NoRoute\"}");
                else exchange.sendResponseHeaders(503, -1);
            }
        });
        quote(bearer, DRAFT.replace(" Sam Lee ", " ")).andExpect(status().isBadRequest());
        quote(bearer, DRAFT.replace(" 4B ", "x".repeat(101))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_STOP_DETAILS"));
        quote(bearer, DRAFT.replace("40.7484", "40.758").replace("-73.9857", "-73.98"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IDENTICAL_STOPS"));
        quote(bearer, DRAFT.replace("40.7484", "0")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.stop").value("delivery"));
        assertEquals(0, calls.get());
        quote(bearer, DRAFT).andExpect(status().is(422)).andExpect(jsonPath("$.code").value("NO_ROUTE"))
                .andExpect(jsonPath("$.pricing").doesNotExist());
        mvc.perform(post("/api/v1/orders").header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType("application/json").content(DRAFT))
                .andExpect(status().isServiceUnavailable());
        quote(bearer, DRAFT).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("ROUTING_UNAVAILABLE"));
        assertEquals(0L, jdbc.sql("SELECT count(*) FROM orders WHERE customer_id = ?")
                .param(owner).query(Long.class).single());
    }

    // Use the real router, pricing, ETA, HTTP and PostgreSQL paths. Only OSRM and Auth are fixtures.
    private java.util.concurrent.atomic.AtomicInteger changingRoute(String meters, String seconds) {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        routing = auth.createContext("/route/v1/driving/", exchange -> {
            try (exchange) {
                boolean preview = calls.incrementAndGet() == 1;
                respond(exchange, """
                        {"code":"Ok","waypoints":[{"distance":0,"location":[-73.98,40.758]},
                        {"distance":0,"location":[-73.9857,40.7484]}],
                        "routes":[{"distance":%s,"duration":%s,"geometry":{"type":"LineString",
                        "coordinates":[[-73.98,40.758],[-73.9857,40.7484]]}}]}
                        """.formatted(preview ? "1609.344" : meters, preview ? "60" : seconds));
            }
        });
        return calls;
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "1613.36735, 60,       200, 210, 840",
            "1613.36736, 60.00001, 201, 211, 841",
            "1613.36737, 60.99999, 201, 211, 841",
            "804.672,    0.01,     100, 151, 781"
    })
    void bookingRecalculatesBothBoundsAndRoundsOnlyFinalCents(String meters, String seconds,
                                                               int fee, int low, int high) throws Exception {
        UUID owner = UUID.randomUUID();
        String bearer = customerAuth("changed-route", owner);
        quoteProfile(owner, true);
        var calls = changingRoute(meters, seconds);
        quote(bearer, DRAFT).andExpect(status().isOk())
                .andExpect(jsonPath("$.pricing.totalCents").value(700))
                .andExpect(jsonPath("$.eta.minimumSeconds").value(210))
                .andExpect(jsonPath("$.eta.maximumSeconds").value(840));
        mvc.perform(post("/api/v1/orders").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType("application/json").content(DRAFT)).andExpect(status().isCreated());
        assertEquals(2, calls.get());
        assertEquals(1L, jdbc.sql("""
                SELECT count(*) FROM orders o
                JOIN order_initial_quotes q ON q.order_id = o.id
                JOIN order_delivery_details d ON d.order_id = o.id
                JOIN order_outbox e ON e.order_id = o.id
                WHERE customer_id = ? AND distance_meters = ? AND drive_seconds = ?
                  AND base_fee_cents = 500 AND rate_cents_per_mile = 200
                  AND distance_fee_cents = ? AND total_cents = ?
                  AND eta_min_seconds = ? AND eta_max_seconds = ?
                  AND d.sender_full_name = 'Alex Rivera' AND d.recipient_full_name = 'Sam Lee'
                  AND d.pickup_unit = '4B' AND d.delivery_instructions = 'Ring once'
                  AND e.payload->>'eventType' = 'OrderCreated'
                """).param(owner).param(new java.math.BigDecimal(meters)).param(new java.math.BigDecimal(seconds))
                .param(fee).param(500 + fee).param(low).param(high).query(Long.class).single());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "0, 60, 422, NO_ROUTE",
            "1000, 0, 422, NO_ROUTE",
            "100000000000, 60, 503, QUOTE_UNAVAILABLE",
            "1000, 2147483647, 503, QUOTE_UNAVAILABLE"
    })
    void unusableRecalculationCannotBookAnEarlierQuote(String meters, String seconds,
                                                       int httpStatus, String code) throws Exception {
        UUID owner = UUID.randomUUID();
        String bearer = customerAuth("unusable-route", owner);
        quoteProfile(owner, true);
        var calls = changingRoute(meters, seconds);
        quote(bearer, DRAFT).andExpect(status().isOk());
        mvc.perform(post("/api/v1/orders").header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType("application/json").content(DRAFT))
                .andExpect(status().is(httpStatus)).andExpect(jsonPath("$.code").value(code));
        assertEquals(2, calls.get());
        assertEquals(0L, jdbc.sql("SELECT count(*) FROM orders WHERE customer_id = ?")
                .param(owner).query(Long.class).single());
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, String response) throws IOException {
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private String customerAuth(String token, UUID userId) {
        Jwt decoded = Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .subject(userId.toString())
                .claim("role", "CUSTOMER")
                .build();

        when(jwtDecoder.decode(token)).thenReturn(decoded);
        return "Bearer " + token;
    }

    private Order createOrder(UUID owner) {
        return orders.create(owner,
                new Order.Location("Test pickup", new BigDecimal("12.965480"),
                        new BigDecimal("77.599410")),
                new Order.Location("Test delivery", new BigDecimal("12.948320"),
                        new BigDecimal("77.621750")));
    }
}
