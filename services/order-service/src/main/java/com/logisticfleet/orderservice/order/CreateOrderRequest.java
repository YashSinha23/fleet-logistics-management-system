package com.logisticfleet.orderservice.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record CreateOrderRequest(
        @NotNull @Valid LocationInput pickup,
        @NotNull @Valid LocationInput delivery,
        Recipient recipient
) {
    public CreateOrderRequest {
        // Existing two-stop clients book for the authenticated customer.
        if (recipient == null) recipient = Recipient.SELF;
    }

    public record LocationInput(
            @NotBlank String address,
            @NotNull @DecimalMin("-90") @DecimalMax("90")
            @Digits(integer = 3, fraction = 6) BigDecimal latitude,
            @NotNull @DecimalMin("-180") @DecimalMax("180")
            @Digits(integer = 3, fraction = 6) BigDecimal longitude,
            String unit,
            String instructions
    ) {
        BookingStop toStop() {
            return new BookingStop(new Order.Location(address.strip(), latitude, longitude), unit, instructions);
        }
    }
}
