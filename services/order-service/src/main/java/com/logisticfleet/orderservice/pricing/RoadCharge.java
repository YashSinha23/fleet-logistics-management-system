package com.logisticfleet.orderservice.pricing;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** A USD fee breakdown for one validated pickup-to-delivery road leg. */
public record RoadCharge(BigDecimal distanceMeters, int baseFeeCents, int rateCentsPerMile,
                         int distanceFeeCents) {
    private static final BigDecimal METERS_PER_MILE = new BigDecimal("1609.344");

    public static RoadCharge calculate(double distanceMeters, PricingProperties rates) {
        if (!Double.isFinite(distanceMeters) || distanceMeters <= 0) {
            throw new IllegalArgumentException("A positive road distance is required");
        }
        BigDecimal meters = BigDecimal.valueOf(distanceMeters);
        // The base fee is already whole cents. Round only once, without rounding miles first.
        int fee = meters.multiply(BigDecimal.valueOf(rates.rateCentsPerMile()))
                .divide(METERS_PER_MILE, 0, RoundingMode.HALF_UP)
                .intValueExact();
        return new RoadCharge(meters, rates.baseFeeCents(), rates.rateCentsPerMile(), fee);
    }

    public long totalCents() {
        return (long) baseFeeCents + distanceFeeCents;
    }
}
