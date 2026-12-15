package com.github.ketanbage282.cache_stampede_spring_boot_starter;

public enum StoreFailureMode {
    /** Bypass the cache and call the method when Redis is unavailable. Default, because a cache is an optimization. */
    FAIL_OPEN,
    /** Throw when Redis is unavailable. */
    FAIL_CLOSED
}