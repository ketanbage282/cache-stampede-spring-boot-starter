package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import java.time.Duration;

public interface CacheMetrics {

    CacheMetrics NOOP = new CacheMetrics() {
    };

    /** What happened to a request: hit, negative_hit, loaded, waited, wait_timeout, load_error, store_unavailable. */
    default void request(String outcome) {
    }

    /** One call of the real loader. result is success or error. */
    default void load(String result, Duration duration) {
    }

    /** A failed Redis operation: read, lock, write, evict or unlock. */
    default void storeError(String operation) {
    }
}