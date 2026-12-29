package com.logisticfleet.orderservice.pricing;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** USD cents. Only the pickup-to-delivery road leg is billable. */
@Validated
@ConfigurationProperties("fleet.pricing")
public record PricingProperties(@Positive int baseFeeCents, @Positive int rateCentsPerMile) {}
