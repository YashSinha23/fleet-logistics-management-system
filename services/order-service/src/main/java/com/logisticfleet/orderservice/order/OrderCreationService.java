package com.logisticfleet.orderservice.order;

import com.logisticfleet.events.FleetEvents;
import com.logisticfleet.orderservice.events.OrderOutboxRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

@Service
public class OrderCreationService {

    private final OrderRepository orders;
    private final OrderOutboxRepository outbox;
    private final JsonMapper json;

    public OrderCreationService(
            OrderRepository orders,
            OrderOutboxRepository outbox,
            JsonMapper json
    ) {
        this.orders = orders;
        this.outbox = outbox;
        this.json = json;
    }

    @Transactional
    public Order create(UUID customerId, Order.Location pickup, Order.Location delivery) {
        Order saved = orders.create(customerId, pickup, delivery);
        var event = new FleetEvents.OrderCreated(
                UUID.randomUUID(),
                FleetEvents.ORDER_CREATED,
                FleetEvents.V1,
                saved.createdAt(),
                saved.id(),
                coordinates(saved.pickup()),
                coordinates(saved.delivery())
        );

        outbox.append(
                event.eventId(),
                saved.id(),
                FleetEvents.ORDERS_TOPIC,
                json.writeValueAsString(event)
        );
        return saved;
    }

    private static FleetEvents.Coordinates coordinates(Order.Location location) {
        return new FleetEvents.Coordinates(location.latitude(), location.longitude());
    }
}