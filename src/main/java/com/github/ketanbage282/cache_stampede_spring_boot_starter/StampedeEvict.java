package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Removes a cache entry after the annotated method returns successfully. */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface StampedeEvict {

    /** Logical cache name, the same as in {@link StampedeCache#cache()}. */
    String cache();

    /** SpEL expression for the cache key to remove. */
    String key();
}