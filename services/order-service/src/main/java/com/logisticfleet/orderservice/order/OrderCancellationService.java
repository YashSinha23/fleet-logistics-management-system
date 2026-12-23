package com.logisticfleet.orderservice.order;

import com.logisticfleet.events.FleetEvents;
import com.logisticfleet.orderservice.events.OrderOutboxRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;
import java.util.UUID;

@Service
public class OrderCancellationService {

    private final OrderRepository orders;
    private final OrderOutboxRepository outbox;
    private final JsonMapper json;

    public OrderCancellationService(OrderRepository orders, OrderOutboxRepository outbox, JsonMapper json) {
        this.orders = orders;
        this.outbox = outbox;
        this.json = json;
    }

    @Transactional
    public Optional<Order> cancelPending(UUID orderId, UUID customerId) {
        Optional<Order> cancelled = orders.cancelPendingForCustomer(orderId, customerId);
        cancelled.ifPresent(order -> {
            var event = new FleetEvents.OrderCancelled(
                    UUID.randomUUID(), FleetEvents.ORDER_CANCELLED, FleetEvents.V1,
                    order.updatedAt(), order.id(), order.updatedAt());
            outbox.append(event.eventId(), order.id(), FleetEvents.ORDERS_TOPIC,
                    json.writeValueAsString(event));
        });
        return cancelled;
    }
}
