package com.github.ketanbage282.cache_stampede_spring_boot_starter;

/**
 * A cached value, or a marker meaning "the method returned null".
 * softExpiresAtMillis is used by early refresh (0 means none).
 */
public record CacheEntry(boolean nullValue, Object value, long softExpiresAtMillis) {

    public static CacheEntry of(Object value, long softExpiresAtMillis) {
        return new CacheEntry(false, value, softExpiresAtMillis);
    }

    public static CacheEntry nullEntry(long softExpiresAtMillis) {
        return new CacheEntry(true, null, softExpiresAtMillis);
    }

    public Object valueOrNull() {
        return nullValue ? null : value;
    }
}