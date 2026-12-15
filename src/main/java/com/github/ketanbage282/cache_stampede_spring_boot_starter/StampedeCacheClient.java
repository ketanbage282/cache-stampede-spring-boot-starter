package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class StampedeCacheClient {

    private static final Logger log = LoggerFactory.getLogger(StampedeCacheClient.class);
    private static final long MIN_POLL_MILLIS = 10;
    private static final long MAX_POLL_MILLIS = 50;

    private final CacheStore store;
    private final CacheStampedeProperties props;

    public StampedeCacheClient(CacheStore store, CacheStampedeProperties props) {
        this.store = store;
        this.props = props;
    }

    /** Convenience form for loaders that throw no checked exceptions. */
    public <T> T get(String cache, String key, LoadOptions options, Supplier<T> loader) {
        try {
            return getOrLoad(cache, key, options, loader::get);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t); // cannot happen with a Supplier
        }
    }

    /** Returns the cached value, loading it once across all callers when it is missing. */
    @SuppressWarnings("unchecked")
    public <T> T getOrLoad(String cache, String key, LoadOptions options, Loader<T> loader) throws Throwable {
        String logicalKey = cache + ":" + key;

        Optional<CacheEntry> cached = store.get(logicalKey);
        if (cached.isPresent()) {
            return (T) cached.get().valueOrNull();
        }

        Optional<String> token = store.tryLockLoad(logicalKey, props.getLoadLease());
        if (token.isPresent()) {
            return loadAsWinner(logicalKey, token.get(), options, loader);
        }

        // Someone else is loading it. Poll the cache until the value appears or the wait is over.
        long deadline = System.nanoTime() + options.waitTime().toNanos();
        while (System.nanoTime() < deadline) {
            if (!pause(deadline)) {
                break; // interrupted
            }
            cached = store.get(logicalKey);
            if (cached.isPresent()) {
                return (T) cached.get().valueOrNull();
            }
            // The lock may have been released without a value (the loader threw). Then take over.
            token = store.tryLockLoad(logicalKey, props.getLoadLease());
            if (token.isPresent()) {
                return loadAsWinner(logicalKey, token.get(), options, loader);
            }
        }

        if (props.getOnWaitTimeout() == WaitTimeoutMode.FAIL) {
            throw new CacheLoadTimeoutException(logicalKey);
        }
        log.warn("Timed out waiting for '{}' to be loaded elsewhere, loading it in this caller", logicalKey);
        T value = loader.load();
        write(logicalKey, value, options);
        return value;
    }

    public void evict(String cache, String key) {
        store.evict(cache + ":" + key);
    }

    @SuppressWarnings("unchecked")
    private <T> T loadAsWinner(String logicalKey, String token, LoadOptions options, Loader<T> loader)
            throws Throwable {
        try {
            // Another caller may have stored the value between our miss and winning the lock.
            Optional<CacheEntry> again = store.get(logicalKey);
            if (again.isPresent()) {
                return (T) again.get().valueOrNull();
            }
            T value = loader.load();
            write(logicalKey, value, options);
            return value;
        } finally {
            unlockQuietly(logicalKey, token);
        }
    }

    private void write(String logicalKey, Object value, LoadOptions options) {
        if (value == null) {
            if (options.cacheNulls()) {
                store.put(logicalKey, CacheEntry.nullEntry(0),
                        TtlJitter.apply(options.nullTtl(), options.jitterPercent()));
            }
            return;
        }
        store.put(logicalKey, CacheEntry.of(value, 0),
                TtlJitter.apply(options.ttl(), options.jitterPercent()));
    }

    private void unlockQuietly(String logicalKey, String token) {
        try {
            store.unlockLoad(logicalKey, token);
        } catch (RuntimeException e) {
            // The load lock expires on its own, so a failed unlock must not hide the real result.
            log.warn("Could not release the load lock for '{}'", logicalKey, e);
        }
    }

    /** Sleeps 10 to 50 ms (never past the deadline). Returns false if the thread was interrupted. */
    private static boolean pause(long deadlineNanos) {
        long remainingMillis = Math.max(1, TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime()));
        long sleepMillis = Math.min(remainingMillis,
                ThreadLocalRandom.current().nextLong(MIN_POLL_MILLIS, MAX_POLL_MILLIS + 1));
        try {
            Thread.sleep(sleepMillis);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}