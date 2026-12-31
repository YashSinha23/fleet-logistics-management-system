package com.logisticfleet.orderservice;

import com.logisticfleet.events.FleetEvents;
import com.logisticfleet.orderservice.eta.DeliveryEta;
import com.logisticfleet.orderservice.location.QuoteService;
import com.logisticfleet.orderservice.events.OrderOutboxRepository;
import com.logisticfleet.orderservice.order.BookingStop;
import com.logisticfleet.orderservice.order.Order;
import com.logisticfleet.orderservice.order.OrderCancellationService;
import com.logisticfleet.orderservice.order.OrderCreationService;
import com.logisticfleet.orderservice.order.OrderRepository;
import com.logisticfleet.orderservice.order.Recipient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;

@SpringBootTest
@ActiveProfiles("test")
class OrderCreationServiceTests {

    private static final BookingStop PICKUP = new BookingStop(new Order.Location(
            "Test pickup", new BigDecimal("40.752700"), new BigDecimal("-73.984200")), "4B", "Ask at reception");
    private static final BookingStop DELIVERY = new BookingStop(new Order.Location(
            "Test delivery", new BigDecimal("40.748400"), new BigDecimal("-73.985700")), null, null);

    private static final QuoteService.Quote QUOTE = new QuoteService.Quote("Alex Rivera",
            new QuoteService.RecipientSummary("SELF", "Alex Rivera"), null, null, 1467.9, 183.7,
            new QuoteService.Pricing("USD", 500, 200, 182, 682), new DeliveryEta(334, 964));

    private final UUID customerId = UUID.randomUUID();

    @Autowired
    private OrderCreationService orderCreation;

    @Autowired
    private OrderCancellationService orderCancellation;

    @Autowired
    private OrderRepository orders;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private JsonMapper json;

    @MockitoSpyBean
    private OrderOutboxRepository outbox;

    @Test
    void commitsOrderAndPendingEventTogether() {
        Order saved = orderCreation.create(customerId, PICKUP, DELIVERY, "Alex Rivera", Recipient.SELF, QUOTE);

        String status = jdbc.sql("SELECT status FROM orders WHERE id = :id")
                .param("id", saved.id())
                .query(String.class)
                .single();

        var event = jdbc.sql("""
                SELECT event_id, CAST(payload AS text) AS payload
                FROM order_outbox
                WHERE order_id = :id AND topic = :topic AND published_at IS NULL
                """)
                .param("id", saved.id())
                .param("topic", FleetEvents.ORDERS_TOPIC)
                .query((rs, rowNum) -> {
                    var decoded = json.readValue(
                            rs.getString("payload"), FleetEvents.OrderCreated.class);
                    assertEquals(rs.getObject("event_id", UUID.class), decoded.eventId());
                    return decoded;
                })
                .single();

        assertEquals("Alex Rivera", jdbc.sql("SELECT sender_full_name FROM order_delivery_details WHERE order_id = ?")
                .param(saved.id()).query(String.class).single());
        assertEquals("PENDING", status);
        assertEquals(saved.id(), event.orderId());
        assertEquals(FleetEvents.ORDER_CREATED, event.eventType());
        assertEquals(FleetEvents.V1, event.schemaVersion());
        assertEquals(saved.createdAt(), event.occurredAt());
        assertEquals(new FleetEvents.Coordinates(
                saved.pickup().latitude(), saved.pickup().longitude()), event.pickup());
        assertEquals(new FleetEvents.Coordinates(
                saved.delivery().latitude(), saved.delivery().longitude()), event.delivery());
    }

    @Test
    void rollsBackBothRowsWhenCreationFailsAfterTheInserts() {
        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new IllegalStateException("Test failure after outbox insert");
        }).when(outbox).append(any(UUID.class), any(UUID.class), anyString(), anyString());

        var failure = assertThrows(IllegalStateException.class,
                () -> orderCreation.create(customerId, PICKUP, DELIVERY, "Alex Rivera", Recipient.SELF, QUOTE));
        assertEquals("Test failure after outbox insert", failure.getMessage());

        var eventId = ArgumentCaptor.forClass(UUID.class);
        verify(outbox).append(eventId.capture(), any(UUID.class), anyString(), anyString());

        assertTrue(jdbc.sql("SELECT id FROM orders WHERE customer_id = :customer")
                .param("customer", customerId)
                .query(UUID.class)
                .list()
                .isEmpty());
        assertTrue(jdbc.sql("SELECT event_id FROM order_outbox WHERE event_id = :id")
                .param("id", eventId.getValue())
                .query(UUID.class)
                .optional()
                .isEmpty());
    }

    @Test
    void rollsBackCancellationWhenStagingTheEventFails() {
        Order order = orderCreation.create(customerId, PICKUP, DELIVERY, "Alex Rivera", Recipient.SELF, QUOTE);
        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new IllegalStateException("Test failure after cancellation event insert");
        }).when(outbox).append(any(UUID.class), eq(order.id()), anyString(), anyString());

        var failure = assertThrows(IllegalStateException.class,
                () -> orderCancellation.cancelPending(order.id(), customerId));

        assertEquals("Test failure after cancellation event insert", failure.getMessage());
        assertEquals(Order.Status.PENDING, orders.findById(order.id()).orElseThrow().status());
        assertEquals(0L, jdbc.sql("""
                SELECT COUNT(*) FROM order_outbox
                WHERE order_id = :id AND payload ->> 'eventType' = 'OrderCancelled'
                """).param("id", order.id()).query(Long.class).single());
    }

    @AfterEach
    void removeTestData() {
        jdbc.sql("""
                DELETE FROM order_outbox
                WHERE order_id IN (SELECT id FROM orders WHERE customer_id = :customer)
                """)
                .param("customer", customerId)
                .update();
        jdbc.sql("""
                DELETE FROM order_delivery_details
                WHERE order_id IN (SELECT id FROM orders WHERE customer_id = :customer)
                """).param("customer", customerId).update();
        jdbc.sql("DELETE FROM order_initial_quotes WHERE order_id IN (SELECT id FROM orders WHERE customer_id = ?)")
                .param(customerId).update();
        jdbc.sql("DELETE FROM orders WHERE customer_id = :customer")
                .param("customer", customerId)
                .update();
    }
}
