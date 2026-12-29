package com.logisticfleet.orderservice.pricing;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class RoadChargeTests {
    private final PricingProperties rates = new PricingProperties(500, 200);

    @ParameterizedTest
    @CsvSource({"0.1,0", "804.672,100", "1609.344,200", "4023.36,500",
            "1467.9,182", "1613.36735,200", "1613.36736,201", "1613.36737,201"})
    void chargesExactRoadDistanceWithOneRoundingStep(double meters, int cents) {
        var charge = RoadCharge.calculate(meters, rates);
        assertEquals(meters, charge.distanceMeters().doubleValue());
        assertEquals(500, charge.baseFeeCents());
        assertEquals(200, charge.rateCentsPerMile());
        assertEquals(cents, charge.distanceFeeCents());
        assertEquals(500L + cents, charge.totalCents());
    }

    @Test
    void usesConfiguredRatesForFractionalMiles() {
        var charge = RoadCharge.calculate(804.672, new PricingProperties(525, 215));
        assertEquals(108, charge.distanceFeeCents());
        assertEquals(633, charge.totalCents());
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void invalidDistanceCannotProduceABaseOnlyPrice(double meters) {
        assertThrows(IllegalArgumentException.class, () -> RoadCharge.calculate(meters, rates));
    }

    @Test
    void handlesDatabaseMoneyLimitsWithoutWrapping() {
        var maximum = new PricingProperties(Integer.MAX_VALUE, Integer.MAX_VALUE);
        assertEquals(4294967294L, RoadCharge.calculate(1609.344, maximum).totalCents());
        assertThrows(ArithmeticException.class, () -> RoadCharge.calculate(3218.688, maximum));
    }
}
