package com.logisticfleet.fleetassignmentservice.assignment;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

public record AssignmentRequest(

        @NotNull
        UUID orderId,

        @NotNull
        @DecimalMin("-90")
        @DecimalMax("90")
        BigDecimal pickupLatitude,

        @NotNull
        @DecimalMin("-180")
        @DecimalMax("180")
        BigDecimal pickupLongitude

) {
}