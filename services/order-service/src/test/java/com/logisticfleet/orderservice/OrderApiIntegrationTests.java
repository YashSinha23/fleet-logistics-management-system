package com.logisticfleet.orderservice;

import com.logisticfleet.orderservice.order.Order;
import com.logisticfleet.orderservice.order.OrderRepository;
import com.sun.net.httpserver.HttpServer;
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

@SpringBootTest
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

    @DynamicPropertySource
    static void profileServer(DynamicPropertyRegistry registry) throws IOException {
        auth = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        auth.start();
        registry.add("AUTH_SERVICE_URL", () -> "http://127.0.0.1:" + auth.getAddress().getPort());
    }

    @AfterAll
    static void stopAuth() {
        if (auth != null) auth.stop(0);
    }

    @Test
    void profileCompletionUnlocksBookingWithTheSameToken() throws Exception {
        UUID id = UUID.randomUUID();
        String bearer = customerAuth("legacy-customer", id);
        var responses = new java.util.concurrent.ConcurrentLinkedQueue<>(java.util.List.of(
                "{}", "{\"id\":\"" + UUID.randomUUID() + "\",\"profileComplete\":true}",
                "{\"id\":\"" + id + "\",\"profileComplete\":false}",
                "{\"id\":\"" + id + "\",\"profileComplete\":true}"));
        String complete = responses.stream().toList().getLast();
        responses.add(complete);
        responses.add(complete);
        auth.createContext("/api/v1/auth/me", exchange -> {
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
        assertEquals(1L, jdbc.sql("SELECT count(*) FROM orders WHERE customer_id = ?")
                .param(id).query(Long.class).single());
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
