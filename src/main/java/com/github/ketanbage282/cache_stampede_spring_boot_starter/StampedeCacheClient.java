package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import java.time.Duration;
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

    /**
     * Internal signal: the cache store could not be reached. It never leaves this class, so an
     * exception thrown by the user's own method can never be mistaken for a Redis failure.
     */
    private static final class StoreUnavailable extends RuntimeException {

        StoreUnavailable(String operation, Throwable cause) {
            super("Cache store unavailable during " + operation, cause);
        }
    }

    private final CacheStore store;
    private final CacheStampedeProperties props;
    private final CacheMetrics metrics;

    public StampedeCacheClient(CacheStore store, CacheStampedeProperties props) {
        this(store, props, CacheMetrics.NOOP);
    }

    public StampedeCacheClient(CacheStore store, CacheStampedeProperties props, CacheMetrics metrics) {
        this.store = store;
        this.props = props;
        this.metrics = metrics;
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
    public <T> T getOrLoad(String cache, String key, LoadOptions options, Loader<T> loader) throws Throwable {
        String logicalKey = cache + ":" + key;
        try {
            return readOrLoad(logicalKey, options, loader);
        } catch (StoreUnavailable e) {
            // The loader has not run yet: StoreUnavailable is only thrown by reads and lock attempts.
            metrics.request("store_unavailable");
            if (props.getOnStoreFailure() == StoreFailureMode.FAIL_CLOSED) {
                throw new CacheStoreException("The cache store is unavailable for '" + logicalKey + "'", e.getCause());
            }
            log.warn("{} for '{}', calling the method without the cache (fail-open)",
                    e.getMessage(), logicalKey, e.getCause());
            return timedLoad(loader);
        }
    }

    public void evict(String cache, String key) {
        String logicalKey = cache + ":" + key;
        try {
            store.evict(logicalKey);
        } catch (RuntimeException e) {
            metrics.storeError("evict");
            if (props.getOnStoreFailure() == StoreFailureMode.FAIL_CLOSED) {
                throw new CacheStoreException("Could not evict '" + logicalKey + "'", e);
            }
            log.warn("Could not evict '{}'. The entry stays cached until its ttl runs out.", logicalKey, e);
        }
    }

    @SuppressWarnings("unchecked")
    private <T> T readOrLoad(String logicalKey, LoadOptions options, Loader<T> loader) throws Throwable {
        Optional<CacheEntry> cached = read(logicalKey);
        if (cached.isPresent()) {
            CacheEntry entry = cached.get();
            metrics.request(entry.nullValue() ? "negative_hit" : "hit");
            return (T) entry.valueOrNull();
        }

        Optional<String> token = lock(logicalKey);
        if (token.isPresent()) {
            return loadAsWinner(logicalKey, token.get(), options, loader);
        }

        // Someone else is loading it. Poll the cache until the value appears or the wait is over.
        long deadline = System.nanoTime() + options.waitTime().toNanos();
        while (System.nanoTime() < deadline) {
            if (!pause(deadline)) {
                break; // interrupted
            }
            cached = read(logicalKey);
            if (cached.isPresent()) {
                metrics.request("waited");
                return (T) cached.get().valueOrNull();
            }
            // The lock may have been released without a value (the loader threw). Then take over.
            token = lock(logicalKey);
            if (token.isPresent()) {
                return loadAsWinner(logicalKey, token.get(), options, loader);
            }
        }

        metrics.request("wait_timeout");
        if (props.getOnWaitTimeout() == WaitTimeoutMode.FAIL) {
            throw new CacheLoadTimeoutException(logicalKey);
        }
        log.warn("Timed out waiting for '{}' to be loaded elsewhere, loading it in this caller", logicalKey);
        T value = timedLoad(loader);
        write(logicalKey, value, options);
        return value;
    }

    @SuppressWarnings("unchecked")
    private <T> T loadAsWinner(String logicalKey, String token, LoadOptions options, Loader<T> loader)
            throws Throwable {
        try {
            // Another caller may have stored the value between our miss and winning the lock.
            Optional<CacheEntry> again = read(logicalKey);
            if (again.isPresent()) {
                metrics.request("waited");
                return (T) again.get().valueOrNull();
            }
            T value;
            try {
                value = timedLoad(loader);
            } catch (Throwable t) {
                metrics.request("load_error");
                throw t;
            }
            write(logicalKey, value, options);
            metrics.request("loaded");
            return value;
        } finally {
            unlockQuietly(logicalKey, token);
        }
    }

    /** Calls the user's method and records the load. Exceptions from the method propagate untouched. */
    private <T> T timedLoad(Loader<T> loader) throws Throwable {
        long begin = System.nanoTime();
        try {
            T value = loader.load();
            metrics.load("success", Duration.ofNanos(System.nanoTime() - begin));
            return value;
        } catch (Throwable t) {
            metrics.load("error", Duration.ofNanos(System.nanoTime() - begin));
            throw t;
        }
    }

    private Optional<CacheEntry> read(String logicalKey) {
        try {
            return store.get(logicalKey);
        } catch (RuntimeException e) {
            metrics.storeError("read");
            throw new StoreUnavailable("read", e);
        }
    }

    private Optional<String> lock(String logicalKey) {
        try {
            return store.tryLockLoad(logicalKey, props.getLoadLease());
        } catch (RuntimeException e) {
            metrics.storeError("lock");
            throw new StoreUnavailable("lock", e);
        }
    }

    private void write(String logicalKey, Object value, LoadOptions options) {
        try {
            if (value == null) {
                if (options.cacheNulls()) {
                    store.put(logicalKey, CacheEntry.nullEntry(0),
                            TtlJitter.apply(options.nullTtl(), options.jitterPercent()));
                }
                return;
            }
            store.put(logicalKey, CacheEntry.of(value, 0),
                    TtlJitter.apply(options.ttl(), options.jitterPercent()));
        } catch (IllegalArgumentException e) {
            throw e; // the value cannot be cached (for example not Serializable): a programming error, so surface it
        } catch (RuntimeException e) {
            // The value is already loaded, so a failed write must not fail the request.
            metrics.storeError("write");
            log.warn("Could not store '{}' in the cache, returning the loaded value anyway", logicalKey, e);
        }
    }

    private void unlockQuietly(String logicalKey, String token) {
        try {
            store.unlockLoad(logicalKey, token);
        } catch (RuntimeException e) {
            // The load lock expires on its own, so a failed unlock must not hide the real result.
            metrics.storeError("unlock");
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