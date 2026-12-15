package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class CacheStoreFailureTest {

    static class FlakyStore implements CacheStore {

        final Map<String, CacheEntry> data = new ConcurrentHashMap<>();
        final Set<String> locks = ConcurrentHashMap.newKeySet();
        final AtomicBoolean failGet = new AtomicBoolean();
        final AtomicBoolean failLock = new AtomicBoolean();
        final AtomicBoolean failPut = new AtomicBoolean();
        final AtomicBoolean failEvict = new AtomicBoolean();

        private static RuntimeException down() {
            return new RedisConnectionFailureException("down");
        }

        @Override
        public Optional<CacheEntry> get(String key) {
            if (failGet.get()) {
                throw down();
            }
            return Optional.ofNullable(data.get(key));
        }

        @Override
        public void put(String key, CacheEntry entry, Duration ttl) {
            if (failPut.get()) {
                throw down();
            }
            data.put(key, entry);
        }

        @Override
        public void evict(String key) {
            if (failEvict.get()) {
                throw down();
            }
            data.remove(key);
        }

        @Override
        public Optional<String> tryLockLoad(String key, Duration lease) {
            if (failLock.get()) {
                throw down();
            }
            return locks.add(key) ? Optional.of("token") : Optional.empty();
        }

        @Override
        public boolean unlockLoad(String key, String token) {
            return locks.remove(key);
        }
    }

    private final FlakyStore store = new FlakyStore();
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final LoadOptions options =
            LoadOptions.defaults(new CacheStampedeProperties()).withJitterPercent(0);

    private StampedeCacheClient client(StoreFailureMode mode) {
        CacheStampedeProperties props = new CacheStampedeProperties();
        props.setOnStoreFailure(mode);
        return new StampedeCacheClient(store, props, new MicrometerCacheMetrics(registry));
    }

    private double requests(String outcome) {
        return registry.counter("cache.stampede.requests", "outcome", outcome).count();
    }

    private double storeErrors(String operation) {
        return registry.counter("cache.stampede.store.errors", "operation", operation).count();
    }

    @Test
    void failOpenBypassesTheCacheWhenReadingFails() {
        store.failGet.set(true);
        AtomicInteger loads = new AtomicInteger();

        String value = client(StoreFailureMode.FAIL_OPEN)
                .get("events", "k", options, () -> "v" + loads.incrementAndGet());

        assertThat(value).isEqualTo("v1");
        assertThat(loads.get()).isEqualTo(1);
        assertThat(requests("store_unavailable")).isEqualTo(1.0);
        assertThat(storeErrors("read")).isEqualTo(1.0);
    }

    @Test
    void failClosedThrowsAndTheMethodDoesNotRun() {
        store.failGet.set(true);
        AtomicInteger loads = new AtomicInteger();

        assertThatThrownBy(() -> client(StoreFailureMode.FAIL_CLOSED)
                .get("events", "k", options, () -> "v" + loads.incrementAndGet()))
                .isInstanceOf(CacheStoreException.class);

        assertThat(loads.get()).isZero();
        assertThat(requests("store_unavailable")).isEqualTo(1.0);
    }

    @Test
    void failOpenBypassesTheCacheWhenTheLoadLockFails() {
        store.failLock.set(true);
        AtomicInteger loads = new AtomicInteger();

        String value = client(StoreFailureMode.FAIL_OPEN)
                .get("events", "k", options, () -> "v" + loads.incrementAndGet());

        assertThat(value).isEqualTo("v1");
        assertThat(storeErrors("lock")).isEqualTo(1.0);
        assertThat(requests("store_unavailable")).isEqualTo(1.0);
    }

    @Test
    void aFailedWriteDoesNotFailTheRequest() {
        store.failPut.set(true);

        String value = client(StoreFailureMode.FAIL_CLOSED).get("events", "k", options, () -> "v1");

        assertThat(value).isEqualTo("v1"); // even in fail-closed mode, the value was already loaded
        assertThat(storeErrors("write")).isEqualTo(1.0);
        assertThat(requests("loaded")).isEqualTo(1.0);
        assertThat(requests("store_unavailable")).isZero();
    }

    @Test
    void aFailedEvictIsSwallowedWhenFailOpen() {
        store.failEvict.set(true);

        assertThatCode(() -> client(StoreFailureMode.FAIL_OPEN).evict("events", "k"))
                .doesNotThrowAnyException();

        assertThat(storeErrors("evict")).isEqualTo(1.0);
    }

    @Test
    void aFailedEvictThrowsWhenFailClosed() {
        store.failEvict.set(true);

        assertThatThrownBy(() -> client(StoreFailureMode.FAIL_CLOSED).evict("events", "k"))
                .isInstanceOf(CacheStoreException.class);
    }

    @Test
    void anExceptionFromTheMethodIsNotTreatedAsAStoreFailure() {
        AtomicInteger loads = new AtomicInteger();

        assertThatThrownBy(() -> client(StoreFailureMode.FAIL_OPEN).get("events", "k", options, () -> {
            loads.incrementAndGet();
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class).hasMessage("boom");

        assertThat(loads.get()).isEqualTo(1); // not retried by the fail-open fallback
        assertThat(requests("load_error")).isEqualTo(1.0);
        assertThat(requests("store_unavailable")).isZero();
        assertThat(store.locks).isEmpty(); // the load lock was released
    }

    @Test
    void aStoreExceptionThrownByANestedLoaderPassesThroughUntouched() {
        AtomicInteger loads = new AtomicInteger();

        assertThatThrownBy(() -> client(StoreFailureMode.FAIL_OPEN).get("events", "k", options, () -> {
            loads.incrementAndGet();
            throw new CacheStoreException("inner", new RuntimeException("cause"));
        })).isInstanceOf(CacheStoreException.class).hasMessage("inner");

        assertThat(loads.get()).isEqualTo(1);
        assertThat(requests("store_unavailable")).isZero();
    }
}