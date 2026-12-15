package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface StampedeCache {

    /** Logical cache name, part of the Redis key. */
    String cache();

    /** SpEL expression for the cache key, for example {@code "#eventId"}. */
    String key();

    /** How long a value stays cached, for example "10m". Empty means the configured default. */
    String ttl() default "";

    /** Random spread of the TTL, 0 to 100 percent. A negative value means the configured default. */
    int jitterPercent() default -1;

    /** Whether a null result is cached as a marker. */
    boolean cacheNulls() default true;

    /** How long the null marker stays, for example "30s". Empty means the configured default. */
    String nullTtl() default "";

    /** How long to wait for another caller's load, for example "5s". Empty means the configured default. */
    String waitTime() default "";
}