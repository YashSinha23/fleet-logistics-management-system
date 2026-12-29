package com.logisticfleet.orderservice.eta;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.ConfigurationPropertiesBindException;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.StandardEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

class DeliveryEtaTests {
    private static final EtaProperties DEFAULTS = new EtaProperties(180, 120, 360, 30, 90, 60, 90);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(EtaProperties.class)
    static class EtaConfig {}

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(context -> {
                var sources = context.getEnvironment().getPropertySources();
                sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
                sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
                new ConfigDataApplicationContextInitializer().initialize(context);
            })
            .withUserConfiguration(EtaConfig.class);

    @Test
    void approvedDefaultsIgnoreSimulationSpeed() {
        runner.withPropertyValues("simulation.delivery-speed=100").run(context ->
                assertEquals(DEFAULTS, context.getBean(EtaProperties.class)));
    }

    @Test
    void eachAllowanceContributesToTheCorrectBound() {
        runner.withPropertyValues("ETA_ASSIGNMENT_MAX_SECONDS=10", "ETA_PICKUP_TRAVEL_MIN_SECONDS=20",
                "ETA_PICKUP_TRAVEL_MAX_SECONDS=30", "ETA_PICKUP_WAIT_MIN_SECONDS=5",
                "ETA_PICKUP_WAIT_MAX_SECONDS=7", "ETA_PICKUP_DELAY_MAX_SECONDS=8",
                "ETA_DELIVERY_DELAY_MAX_SECONDS=9").run(context ->
                assertEquals(new DeliveryEta(85, 124), DeliveryEta.estimate(60, context.getBean(EtaProperties.class))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ETA_ASSIGNMENT_MAX_SECONDS=-1", "ETA_PICKUP_TRAVEL_MIN_SECONDS=-1",
            "ETA_PICKUP_TRAVEL_MAX_SECONDS=119", "ETA_PICKUP_WAIT_MIN_SECONDS=-1",
            "ETA_PICKUP_WAIT_MAX_SECONDS=29", "ETA_PICKUP_DELAY_MAX_SECONDS=-1",
            "ETA_DELIVERY_DELAY_MAX_SECONDS=-1", "ETA_ASSIGNMENT_MAX_SECONDS=2147483647",
            "ETA_PICKUP_TRAVEL_MAX_SECONDS=bad", "ETA_PICKUP_WAIT_MIN_SECONDS=1.5"})
    void invalidConfigurationPreventsStartup(String setting) {
        runner.withPropertyValues(setting).run(context ->
                assertThat(context.getStartupFailure()).isInstanceOf(ConfigurationPropertiesBindException.class));
    }

    @ParameterizedTest
    @CsvSource({"0.01,151,781,3,14", "30,180,810,3,14", "60,210,840,4,14",
            "183.7,334,964,6,17", "600,750,1380,13,23", "2700,2850,3480,48,58"})
    void roundsUpSecondsAndDisplayMinutes(double drive, int low, int high, int lowMinutes, int highMinutes) {
        var eta = DeliveryEta.estimate(drive, DEFAULTS);
        assertEquals(new DeliveryEta(low, high), eta);
        assertEquals(lowMinutes, eta.minimumMinutes());
        assertEquals(highMinutes, eta.maximumMinutes());
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.MAX_VALUE})
    void rejectsInvalidDuration(double duration) {
        assertThrows(IllegalArgumentException.class, () -> DeliveryEta.estimate(duration, DEFAULTS));
    }

    @Test
    void protectsDatabaseSecondsFromOverflow() {
        int largest = Integer.MAX_VALUE - 780;
        assertEquals(Integer.MAX_VALUE, DeliveryEta.estimate(largest, DEFAULTS).maximumSeconds());
        assertThrows(ArithmeticException.class, () -> DeliveryEta.estimate(largest + 0.1, DEFAULTS));
    }
}
