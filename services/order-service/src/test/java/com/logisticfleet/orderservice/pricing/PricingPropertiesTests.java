package com.logisticfleet.orderservice.pricing;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.ConfigurationPropertiesBindException;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.StandardEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class PricingPropertiesTests {
    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(PricingProperties.class)
    static class PricingConfig {}

    // Load application.properties without inheriting local pricing overrides.
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(context -> {
                var sources = context.getEnvironment().getPropertySources();
                sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
                sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
                new ConfigDataApplicationContextInitializer().initialize(context);
            })
            .withUserConfiguration(PricingConfig.class);

    @Test
    void defaultsToApprovedUsdRates() {
        runner.run(context -> assertThat(context.getBean(PricingProperties.class))
                .isEqualTo(new PricingProperties(500, 200)));
    }

    @Test
    void overridesBothRatesInWholeCents() {
        runner.withPropertyValues("ORDER_BASE_FEE_CENTS=525", "ORDER_RATE_CENTS_PER_MILE=215")
                .run(context -> assertThat(context.getBean(PricingProperties.class))
                        .isEqualTo(new PricingProperties(525, 215)));
    }

    @Test
    void changingTheRateLeavesTheBaseFeeAlone() {
        runner.withPropertyValues("ORDER_RATE_CENTS_PER_MILE=225")
                .run(context -> assertThat(context.getBean(PricingProperties.class))
                        .isEqualTo(new PricingProperties(500, 225)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ORDER_BASE_FEE_CENTS=0", "ORDER_BASE_FEE_CENTS=-1",
            "ORDER_BASE_FEE_CENTS=5.25", "ORDER_BASE_FEE_CENTS=2147483648",
            "ORDER_RATE_CENTS_PER_MILE=0", "ORDER_RATE_CENTS_PER_MILE=-5",
            "ORDER_RATE_CENTS_PER_MILE=invalid", "ORDER_RATE_CENTS_PER_MILE="})
    void invalidRatesPreventStartup(String setting) {
        runner.withPropertyValues(setting).run(context ->
                assertThat(context.getStartupFailure()).isInstanceOf(ConfigurationPropertiesBindException.class));
    }
}
