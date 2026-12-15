package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import java.time.Duration;
import java.util.Optional;

public interface CacheStore {

    /** Returns the entry, or empty on a miss. An unreadable entry counts as a miss. */
    Optional<CacheEntry> get(String key);

    /** Stores the entry with a hard expiry. */
    void put(String key, CacheEntry entry, Duration ttl);

    void evict(String key);

    /** Tries once to win the right to load this key. Returns a token if won, or empty if someone else holds it. */
    Optional<String> tryLockLoad(String key, Duration lease);

    /** Releases the load lock only if the token still owns it. */
    boolean unlockLoad(String key, String token);
}