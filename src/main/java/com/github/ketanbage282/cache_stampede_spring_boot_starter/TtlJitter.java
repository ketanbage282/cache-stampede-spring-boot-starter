package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

public final class TtlJitter {

    private TtlJitter() {
    }

    /** Returns the TTL changed by a random amount between -jitterPercent% and +jitterPercent%. */
    public static Duration apply(Duration ttl, int jitterPercent) {
        return apply(ttl, jitterPercent, ThreadLocalRandom.current().nextDouble());
    }

    /** unit is a number from 0 (inclusive) to 1 (exclusive): 0 gives the lowest TTL, 0.5 the original. */
    static Duration apply(Duration ttl, int jitterPercent, double unit) {
        if (jitterPercent <= 0) {
            return ttl;
        }
        double factor = 1.0 + (unit * 2.0 - 1.0) * jitterPercent / 100.0;
        long millis = Math.max(1, Math.round(ttl.toMillis() * factor));
        return Duration.ofMillis(millis);
    }
}