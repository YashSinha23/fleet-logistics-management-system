package com.logisticfleet.simulationservice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class SimulationRulesTest {
    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(SimulationRules.class)
    @PropertySource("classpath:application-trip-workers.properties")
    static class Settings {}

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(Settings.class);

    @Test
    void packagedSettingsRetainStageFiveTiming() {
        context.run(app -> {
            var rules = app.getBean(SimulationRules.class);
            assertThat(rules).isEqualTo(new SimulationRules(5, 30, 10, 0, 30, 90, 60, 90));
            assertThat(rules.deliverySeconds(TimeUnit.SECONDS.toNanos(5))).isEqualTo(50);
            assertThat(rules.realWaitNanos(30)).isEqualTo(TimeUnit.SECONDS.toNanos(3));
        });
    }

    @Test
    void speedOverridePreservesHeartbeatAndNeverShortensPickupWait() {
        context.withPropertyValues("simulation.delivery-speed=3", "simulation.seed=42").run(app -> {
            var rules = app.getBean(SimulationRules.class);
            assertThat(rules.seed()).isEqualTo(42);
            assertThat(rules.idleHeartbeatSeconds()).isEqualTo(30);
            assertThat(rules.tickSeconds()).isEqualTo(5);
            assertThat(rules.deliverySeconds(rules.realWaitNanos(31))).isGreaterThanOrEqualTo(31);
            assertThat(rules.deliverySeconds(rules.realWaitNanos(31) - 1)).isLessThan(31);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"tick-seconds=0", "tick-seconds=30", "idle-heartbeat-seconds=86",
            "idle-heartbeat-seconds=0", "delivery-speed=0", "delivery-speed=NaN", "delivery-speed=101",
            "min-wait-seconds=91", "min-wait-seconds=-1", "max-pickup-delay-seconds=-1",
            "max-delivery-delay-seconds=2147483647"})
    void unsafeSettingsFailAtBinding(String setting) {
        context.withPropertyValues("simulation." + setting).run(app ->
                assertThat(app.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class));
    }
}
