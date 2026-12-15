package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import java.time.Duration;

import io.micrometer.core.instrument.MeterRegistry;

public class MicrometerCacheMetrics implements CacheMetrics {

    private final MeterRegistry registry;

    public MicrometerCacheMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    public void request(String outcome) {
        registry.counter("cache.stampede.requests", "outcome", outcome).increment();
    }

    @Override
    public void load(String result, Duration duration) {
        registry.counter("cache.stampede.loads", "result", result).increment();
        registry.timer("cache.stampede.load.time", "result", result).record(duration);
    }

    @Override
    public void storeError(String operation) {
        registry.counter("cache.stampede.store.errors", "operation", operation).increment();
    }
}