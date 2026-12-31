package com.logisticfleet.orderservice.order;

import com.logisticfleet.events.FleetEvents;
import com.logisticfleet.orderservice.location.Manhattan;
import com.logisticfleet.orderservice.events.OrderOutboxRepository;
import com.logisticfleet.orderservice.location.QuoteService;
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
    public Order create(UUID customerId, BookingStop pickup, BookingStop delivery,
                        String senderName, Recipient recipient, QuoteService.Quote quote) {
        requireManhattan("pickup", pickup.location());
        requireManhattan("delivery", delivery.location());
        Order saved = orders.create(customerId, pickup.location(), delivery.location());
        orders.saveDeliveryDetails(saved.id(), senderName, recipient, pickup, delivery);
        orders.saveInitialQuote(saved, quote);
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

    private static void requireManhattan(String stop, Order.Location location) {
        if (!Manhattan.covers(location.latitude().doubleValue(), location.longitude().doubleValue())) {
            throw new OutsideManhattan(stop);
        }
    }

    static final class OutsideManhattan extends RuntimeException {
        final String stop;

        OutsideManhattan(String stop) {
            this.stop = stop;
        }
    }

    private static FleetEvents.Coordinates coordinates(Order.Location location) {
        return new FleetEvents.Coordinates(location.latitude(), location.longitude());
    }
}