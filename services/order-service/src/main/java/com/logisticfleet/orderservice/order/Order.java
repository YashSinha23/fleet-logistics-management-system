package com.logisticfleet.orderservice.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record Order(
        UUID id,
        UUID customerId,
        Location pickup,
        Location delivery,
        Status status,
        Instant createdAt,
        Instant updatedAt
) {
    public record Location(
            String address,
            BigDecimal latitude,
            BigDecimal longitude
    ) {}

    public enum Status {
        PENDING, ASSIGNED, IN_TRANSIT, DELIVERED, CANCELLED
    }
}