package com.logisticfleet.orderservice.order;

import com.logisticfleet.orderservice.location.QuoteService;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import java.sql.Types;
import java.util.List;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
public class OrderRepository {

    private static final RowMapper<Order> ORDER_ROW = (rs, rowNumber) -> new Order(
            rs.getObject("id", UUID.class),
            rs.getObject("customer_id", UUID.class),
            new Order.Location(
                    rs.getString("pickup_address"),
                    rs.getBigDecimal("pickup_latitude"),
                    rs.getBigDecimal("pickup_longitude")),
            new Order.Location(
                    rs.getString("delivery_address"),
                    rs.getBigDecimal("delivery_latitude"),
                    rs.getBigDecimal("delivery_longitude")),
            Order.Status.valueOf(rs.getString("status")),
            rs.getObject("created_at", OffsetDateTime.class).toInstant(),
            rs.getObject("updated_at", OffsetDateTime.class).toInstant()
    );

    private final JdbcClient jdbc;

    public OrderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void saveDeliveryDetails(UUID orderId, String senderName, Recipient recipient,
                             BookingStop pickup, BookingStop delivery) {
        jdbc.sql("""
                INSERT INTO order_delivery_details
                    (order_id, sender_full_name, recipient_type, recipient_full_name,
                     pickup_unit, delivery_unit, pickup_instructions, delivery_instructions)
                VALUES (:id, :sender, :type, :recipient,
                        :pickupUnit, :deliveryUnit, :pickupInstructions, :deliveryInstructions)
                """)
                .param("id", orderId)
                .param("sender", senderName)
                .param("type", recipient.type())
                .param("recipient", recipient.fullName(), Types.VARCHAR)
                .param("pickupUnit", pickup.unit(), Types.VARCHAR)
                .param("deliveryUnit", delivery.unit(), Types.VARCHAR)
                .param("pickupInstructions", pickup.instructions(), Types.VARCHAR)
                .param("deliveryInstructions", delivery.instructions(), Types.VARCHAR)
                .update();
    }

    void saveInitialQuote(Order order, QuoteService.Quote quote) {
        var pricing = quote.pricing();
        jdbc.sql("""
                INSERT INTO order_initial_quotes (order_id, distance_meters, drive_seconds,
                    base_fee_cents, rate_cents_per_mile, distance_fee_cents,
                    eta_min_seconds, eta_max_seconds, quoted_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """).param(order.id()).param(quote.distanceMeters()).param(quote.durationSeconds())
                .param(pricing.baseFeeCents()).param(pricing.rateCentsPerMile()).param(pricing.distanceFeeCents())
                .param(quote.eta().minimumSeconds()).param(quote.eta().maximumSeconds())
                .param(order.createdAt().atOffset(java.time.ZoneOffset.UTC)).update();
    }

    public Order create(UUID customerId, Order.Location pickup, Order.Location delivery) {
        return jdbc.sql("""
                INSERT INTO orders (
                    id, customer_id,
                    pickup_address, pickup_latitude, pickup_longitude,
                    delivery_address, delivery_latitude, delivery_longitude
                ) VALUES (
                    :id, :customerId,
                    :pickupAddress, :pickupLatitude, :pickupLongitude,
                    :deliveryAddress, :deliveryLatitude, :deliveryLongitude
                )
                RETURNING *
                """)
                .param("id", UUID.randomUUID())
                .param("customerId", customerId)
                .param("pickupAddress", pickup.address())
                .param("pickupLatitude", pickup.latitude())
                .param("pickupLongitude", pickup.longitude())
                .param("deliveryAddress", delivery.address())
                .param("deliveryLatitude", delivery.latitude())
                .param("deliveryLongitude", delivery.longitude())
                .query(ORDER_ROW)
                .single();
    }

    public Optional<Order> findForCustomer(UUID orderId, UUID customerId) {
        return jdbc.sql("""
                SELECT *
                FROM orders
                WHERE id = :orderId AND customer_id = :customerId
                """)
                .param("orderId", orderId)
                .param("customerId", customerId)
                .query(ORDER_ROW)
                .optional();
    }
    public Optional<Order> findById(UUID orderId) {
        return jdbc.sql("""
            SELECT * FROM orders WHERE id = :orderId
            """)
                .param("orderId", orderId)
                .query(ORDER_ROW)
                .optional();
    }

    public List<Order> listVisibleTo(
            UUID customerId, boolean dispatcher, Order.Status status, int size, long offset
    ) {
        return jdbc.sql("""
            SELECT *
            FROM orders
            WHERE (customer_id = :customerId OR :dispatcher)
              AND (:status IS NULL OR status = :status)
            ORDER BY created_at DESC, id DESC
            LIMIT :size OFFSET :offset
            """)
                .param("customerId", customerId)
                .param("dispatcher", dispatcher)
                .param("status", status == null ? null : status.name(), Types.VARCHAR)
                .param("size", size)
                .param("offset", offset)
                .query(ORDER_ROW)
                .list();
    }

    public void applyDriverAssigned(UUID eventId, UUID orderId, UUID assignmentId, UUID driverId) {
        jdbc.sql("""
                WITH received AS (
                    INSERT INTO processed_driver_assigned_events (event_id, order_id)
                    VALUES (:eventId, :orderId)
                    ON CONFLICT (event_id) DO NOTHING
                    RETURNING order_id
                )
                UPDATE orders
                SET status = 'ASSIGNED', assignment_id = :assignmentId, driver_id = :driverId, updated_at = clock_timestamp()
                FROM received
                WHERE orders.id = received.order_id AND orders.status = 'PENDING'
                """)
                .param("eventId", eventId)
                .param("assignmentId", assignmentId).param("driverId", driverId)
                .param("orderId", orderId)
                .update();
    }

    public Optional<Order> cancelPendingForCustomer(UUID orderId, UUID customerId) {
        return jdbc.sql("""
            UPDATE orders
            SET status = 'CANCELLED', updated_at = clock_timestamp()
            WHERE id = :orderId
              AND customer_id = :customerId
              AND status = 'PENDING'
            RETURNING *
            """)
                .param("orderId", orderId)
                .param("customerId", customerId)
                .query(ORDER_ROW)
                .optional();
    }
}
