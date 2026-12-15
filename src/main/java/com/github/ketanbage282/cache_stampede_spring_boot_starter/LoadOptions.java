package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import java.time.Duration;
import java.util.Objects;

/** Settings for one cached read. refreshAhead is used by early refresh (zero means off). */
public record LoadOptions(Duration ttl, int jitterPercent, boolean cacheNulls, Duration nullTtl,
                          Duration waitTime, Duration refreshAhead) {

    public LoadOptions {
        Objects.requireNonNull(ttl, "ttl");
        Objects.requireNonNull(nullTtl, "nullTtl");
        Objects.requireNonNull(waitTime, "waitTime");
        Objects.requireNonNull(refreshAhead, "refreshAhead");
        if (ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("ttl must be positive");
        }
        if (nullTtl.isZero() || nullTtl.isNegative()) {
            throw new IllegalArgumentException("nullTtl must be positive");
        }
        if (jitterPercent < 0 || jitterPercent > 100) {
            throw new IllegalArgumentException("jitterPercent must be between 0 and 100");
        }
        if (waitTime.isNegative() || refreshAhead.isNegative()) {
            throw new IllegalArgumentException("waitTime and refreshAhead must not be negative");
        }
    }

    public static LoadOptions defaults(CacheStampedeProperties props) {
        return new LoadOptions(props.getDefaultTtl(), props.getDefaultJitterPercent(), true,
                props.getDefaultNullTtl(), props.getDefaultWaitTime(), Duration.ZERO);
    }

    public LoadOptions withTtl(Duration value) {
        return new LoadOptions(value, jitterPercent, cacheNulls, nullTtl, waitTime, refreshAhead);
    }

    public LoadOptions withJitterPercent(int value) {
        return new LoadOptions(ttl, value, cacheNulls, nullTtl, waitTime, refreshAhead);
    }

    public LoadOptions withCacheNulls(boolean value) {
        return new LoadOptions(ttl, jitterPercent, value, nullTtl, waitTime, refreshAhead);
    }

    public LoadOptions withNullTtl(Duration value) {
        return new LoadOptions(ttl, jitterPercent, cacheNulls, value, waitTime, refreshAhead);
    }

    public LoadOptions withWaitTime(Duration value) {
        return new LoadOptions(ttl, jitterPercent, cacheNulls, nullTtl, value, refreshAhead);
    }
}