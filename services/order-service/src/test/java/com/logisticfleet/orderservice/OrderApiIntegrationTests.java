package com.logisticfleet.orderservice;

import com.logisticfleet.orderservice.order.Order;
import com.logisticfleet.orderservice.order.OrderRepository;
import org.junit.jupiter.api.Test;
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
