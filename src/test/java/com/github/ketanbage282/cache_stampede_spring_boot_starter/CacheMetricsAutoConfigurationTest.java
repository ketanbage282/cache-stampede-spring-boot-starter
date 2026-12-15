package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class CacheMetricsAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(CacheStampedeAutoConfiguration.class));

    @Test
    void usesMicrometerWhenARegistryExists() {
        runner.withBean(SimpleMeterRegistry.class).run(ctx ->
                assertThat(ctx.getBean(CacheMetrics.class)).isInstanceOf(MicrometerCacheMetrics.class));
    }

    @Test
    void fallsBackToNoopWithoutARegistry() {
        runner.run(ctx ->
                assertThat(ctx.getBean(CacheMetrics.class)).isSameAs(CacheMetrics.NOOP));
    }
}