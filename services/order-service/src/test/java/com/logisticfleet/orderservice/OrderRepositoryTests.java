package com.logisticfleet.orderservice;

import com.logisticfleet.orderservice.order.Order;
import com.logisticfleet.orderservice.order.OrderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class OrderRepositoryTests {

    @Autowired
    private OrderRepository orders;

    @Test
    void createsPendingOrderAndOnlyFindsItForItsOwner() {
        UUID owner = UUID.randomUUID();
        Order.Location pickup = new Order.Location(
                "Demo pickup", new BigDecimal("12.971600"), new BigDecimal("77.594600"));
        Order.Location delivery = new Order.Location(
                "Demo delivery", new BigDecimal("12.935200"), new BigDecimal("77.624500"));

        Order saved = orders.create(owner, pickup, delivery);

        assertEquals(Order.Status.PENDING, saved.status());
        assertEquals(pickup, saved.pickup());
        assertEquals(delivery, saved.delivery());
        assertNotNull(saved.createdAt());
        assertEquals(saved.createdAt(), saved.updatedAt());
        assertEquals(saved, orders.findForCustomer(saved.id(), owner).orElseThrow());
        assertTrue(orders.findForCustomer(saved.id(), UUID.randomUUID()).isEmpty());
    }
}