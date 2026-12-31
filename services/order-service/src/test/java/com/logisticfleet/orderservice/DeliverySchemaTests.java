package com.logisticfleet.orderservice;

import com.logisticfleet.orderservice.order.Order;
import com.logisticfleet.orderservice.order.OrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DeliverySchemaTests {
    @Autowired JdbcTemplate db;
    @Autowired OrderRepository orders;

    private Order createOrder() {
        return orders.create(UUID.randomUUID(),
                new Order.Location("Midtown", new BigDecimal("40.753000"), new BigDecimal("-73.984000")),
                new Order.Location("Chelsea", new BigDecimal("40.745000"), new BigDecimal("-73.995000")));
    }

    private void details(UUID id, String type, String name) {
        db.update("""
                INSERT INTO order_delivery_details (order_id, sender_full_name, recipient_type,
                    recipient_full_name, pickup_unit, delivery_instructions)
                VALUES (?, 'Alex Rivera', ?, ?, '12B', 'Use side entrance')
                """, id, type, name);
    }

    private void quote(UUID id) {
        db.update("""
                INSERT INTO order_initial_quotes (order_id, distance_meters, base_fee_cents,
                    rate_cents_per_mile, distance_fee_cents, eta_min_seconds, eta_max_seconds, quoted_at)
                VALUES (?, 4023.36, 500, 200, 500, 900, 1500, CURRENT_TIMESTAMP)
                """, id);
    }

    @Test
    void orderReadsWorkBeforeAndAfterAttachingDetailsAndQuote() {
        Order order = createOrder();
        UUID id = order.id();
        assertEquals(order, orders.findForCustomer(id, order.customerId()).orElseThrow());
        details(id, "OTHER", "Sam Lee");
        quote(id);
        var row = db.queryForMap("""
                SELECT * FROM order_delivery_details JOIN order_initial_quotes USING (order_id)
                WHERE order_id = ?
                """, id);
        assertEquals("Sam Lee", row.get("recipient_full_name"));
        assertEquals("12B", row.get("pickup_unit"));
        assertEquals("Use side entrance", row.get("delivery_instructions"));
        assertNull(row.get("delivery_unit"));
        assertNull(row.get("pickup_instructions"));
        assertEquals(1000L, row.get("total_cents"));
        assertEquals(order, orders.findForCustomer(id, order.customerId()).orElseThrow());
    }

    @Test
    void selfUsesSenderAndOnlyOneDetailsRowIsAllowed() {
        UUID id = createOrder().id();
        details(id, "SELF", null);
        assertThrows(DataIntegrityViolationException.class, () -> details(id, "OTHER", "Sam Lee"));
    }

    @Test
    void onlyOneInitialQuoteIsAllowed() {
        UUID id = createOrder().id();
        quote(id);
        assertThrows(DataIntegrityViolationException.class, () -> quote(id));
    }

    @Test
    void detailsRequireAnOrder() {
        assertThrows(DataIntegrityViolationException.class, () -> details(UUID.randomUUID(), "SELF", null));
    }

    @Test
    void quoteRequiresAnOrder() {
        assertThrows(DataIntegrityViolationException.class, () -> quote(UUID.randomUUID()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"sender_full_name = ' '", "recipient_type = 'UNKNOWN'",
            "recipient_type = 'SELF'", "recipient_full_name = NULL", "recipient_full_name = '  '",
            "pickup_unit = ' '", "delivery_instructions = ' '"})
    void rejectsInconsistentDetails(String assignment) {
        UUID id = createOrder().id();
        details(id, "OTHER", "Sam Lee");
        assertThrows(DataIntegrityViolationException.class, () ->
                db.update("UPDATE order_delivery_details SET " + assignment + " WHERE order_id = ?", id));
    }

    @ParameterizedTest
    @ValueSource(strings = {"distance_meters = 0", "distance_meters = 'NaN'", "distance_meters = 'Infinity'",
            "drive_seconds = 0", "drive_seconds = -1", "drive_seconds = 'NaN'", "drive_seconds = 'Infinity'",
            "base_fee_cents = -1", "distance_fee_cents = -1", "rate_cents_per_mile = -1",
            "eta_min_seconds = -1", "eta_max_seconds = 899"})
    void rejectsInvalidQuote(String assignment) {
        UUID id = createOrder().id();
        quote(id);
        assertThrows(DataIntegrityViolationException.class, () ->
                db.update("UPDATE order_initial_quotes SET " + assignment + " WHERE order_id = ?", id));
    }
}
