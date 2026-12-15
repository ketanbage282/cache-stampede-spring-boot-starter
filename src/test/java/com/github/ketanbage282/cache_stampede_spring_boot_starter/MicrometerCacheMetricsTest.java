package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class MicrometerCacheMetricsTest {

    @Test
    void recordsRequestsLoadsAndStoreErrors() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MicrometerCacheMetrics metrics = new MicrometerCacheMetrics(registry);

        metrics.request("hit");
        metrics.request("hit");
        metrics.request("loaded");
        metrics.load("success", Duration.ofMillis(40));
        metrics.storeError("write");

        assertThat(registry.counter("cache.stampede.requests", "outcome", "hit").count()).isEqualTo(2.0);
        assertThat(registry.counter("cache.stampede.requests", "outcome", "loaded").count()).isEqualTo(1.0);
        assertThat(registry.counter("cache.stampede.loads", "result", "success").count()).isEqualTo(1.0);
        assertThat(registry.timer("cache.stampede.load.time", "result", "success").count()).isEqualTo(1);
        assertThat(registry.counter("cache.stampede.store.errors", "operation", "write").count()).isEqualTo(1.0);
    }
}