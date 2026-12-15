package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.Serializable;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class CacheCoreTest {

    record Event(String id, int seats) implements Serializable {
    }

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static LettuceConnectionFactory factory;
    static StringRedisTemplate template;
    static RedisCacheStore store;
    static CacheStampedeProperties props;
    static StampedeCacheClient client;
    static LoadOptions options;

    @BeforeAll
    static void setUp() {
        factory = new LettuceConnectionFactory(redis.getHost(), redis.getMappedPort(6379));
        factory.afterPropertiesSet();
        template = new StringRedisTemplate(factory);
        template.afterPropertiesSet();
        store = new RedisCacheStore(template, "test-stampede:", new JdkValueCodec());
        props = new CacheStampedeProperties();
        client = new StampedeCacheClient(store, props);
        options = LoadOptions.defaults(props).withJitterPercent(0).withWaitTime(Duration.ofSeconds(10));
    }

    @AfterAll
    static void tearDown() {
        factory.destroy();
    }

    private static String uniqueKey() {
        return UUID.randomUUID().toString();
    }

    /** A loader that counts how many times it really runs and returns value-1, value-2, ... */
    private static Supplier<String> loader(AtomicInteger loads, long sleepMillis) {
        return () -> {
            int n = loads.incrementAndGet();
            if (sleepMillis > 0) {
                try {
                    Thread.sleep(sleepMillis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return "value-" + n;
        };
    }

    @Test
    void fiftyThreadsMissingTheSameKeyLoadOnce() throws Exception {
        String key = uniqueKey();
        AtomicInteger loads = new AtomicInteger();
        int threads = 50;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return client.get("events", key, options, loader(loads, 300));
            }));
        }
        start.countDown();

        Set<String> results = new HashSet<>();
        for (Future<String> future : futures) {
            results.add(future.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();

        assertThat(loads.get()).isEqualTo(1);
        assertThat(results).containsExactly("value-1"); // every caller got the same value
    }

    @Test
    void cachedValueIsReturnedWithoutLoading() {
        String key = uniqueKey();
        AtomicInteger loads = new AtomicInteger();

        String first = client.get("events", key, options, loader(loads, 0));
        String second = client.get("events", key, options, loader(loads, 0));

        assertThat(first).isEqualTo("value-1");
        assertThat(second).isEqualTo("value-1");
        assertThat(loads.get()).isEqualTo(1);
    }

    @Test
    void differentKeysLoadIndependently() {
        AtomicInteger loads = new AtomicInteger();

        client.get("events", uniqueKey(), options, loader(loads, 0));
        client.get("events", uniqueKey(), options, loader(loads, 0));

        assertThat(loads.get()).isEqualTo(2);
    }

    @Test
    void sameKeyInADifferentCacheLoadsSeparately() {
        String key = uniqueKey();
        AtomicInteger loads = new AtomicInteger();

        client.get("events", key, options, loader(loads, 0));
        client.get("shows", key, options, loader(loads, 0));

        assertThat(loads.get()).isEqualTo(2);
    }

    @Test
    void nullResultIsCachedAsAMarker() {
        String key = uniqueKey();
        AtomicInteger loads = new AtomicInteger();
        Supplier<String> nullLoader = () -> {
            loads.incrementAndGet();
            return null;
        };

        String first = client.get("events", key, options, nullLoader);
        String second = client.get("events", key, options, nullLoader);

        assertThat(first).isNull();
        assertThat(second).isNull();
        assertThat(loads.get()).isEqualTo(1);
    }

    @Test
    void nullResultIsNotCachedWhenDisabled() {
        String key = uniqueKey();
        AtomicInteger loads = new AtomicInteger();
        Supplier<String> nullLoader = () -> {
            loads.incrementAndGet();
            return null;
        };
        LoadOptions noNulls = options.withCacheNulls(false);

        client.get("events", key, noNulls, nullLoader);
        client.get("events", key, noNulls, nullLoader);

        assertThat(loads.get()).isEqualTo(2);
    }

    @Test
    void loaderExceptionIsNotCachedAndTheLockIsReleased() {
        String key = uniqueKey();
        AtomicInteger loads = new AtomicInteger();

        assertThatThrownBy(() -> client.get("events", key, options, () -> {
            loads.incrementAndGet();
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class).hasMessage("boom");

        long begin = System.nanoTime();
        String value = client.get("events", key, options, loader(loads, 0));
        long elapsedMillis = (System.nanoTime() - begin) / 1_000_000;

        assertThat(value).isEqualTo("value-2");
        assertThat(loads.get()).isEqualTo(2);
        assertThat(elapsedMillis).isLessThan(2000); // a leaked lock would make this wait
    }

    @Test
    void entryExpiresAfterTheTtl() throws Exception {
        String key = uniqueKey();
        AtomicInteger loads = new AtomicInteger();
        LoadOptions shortTtl = options.withTtl(Duration.ofMillis(300));

        client.get("events", key, shortTtl, loader(loads, 0));
        Thread.sleep(600);
        String again = client.get("events", key, shortTtl, loader(loads, 0));

        assertThat(again).isEqualTo("value-2");
        assertThat(loads.get()).isEqualTo(2);
    }

    @Test
    void evictForcesAReload() {
        String key = uniqueKey();
        AtomicInteger loads = new AtomicInteger();

        client.get("events", key, options, loader(loads, 0));
        client.evict("events", key);
        String again = client.get("events", key, options, loader(loads, 0));

        assertThat(again).isEqualTo("value-2");
        assertThat(loads.get()).isEqualTo(2);
    }

    @Test
    void waitTimeoutLoadsInTheCallerByDefault() {
        String key = uniqueKey();
        AtomicInteger loads = new AtomicInteger();
        // Pretend another caller took the load lock and got stuck.
        assertThat(store.tryLockLoad("events:" + key, Duration.ofSeconds(30))).isPresent();

        String value = client.get("events", key, options.withWaitTime(Duration.ofMillis(300)), loader(loads, 0));

        assertThat(value).isEqualTo("value-1");
        assertThat(loads.get()).isEqualTo(1);
    }

    @Test
    void waitTimeoutThrowsWhenConfiguredToFail() {
        String key = uniqueKey();
        CacheStampedeProperties failProps = new CacheStampedeProperties();
        failProps.setOnWaitTimeout(WaitTimeoutMode.FAIL);
        StampedeCacheClient failClient = new StampedeCacheClient(store, failProps);
        assertThat(store.tryLockLoad("events:" + key, Duration.ofSeconds(30))).isPresent();

        assertThatThrownBy(() -> failClient.get("events", key,
                options.withWaitTime(Duration.ofMillis(300)), () -> "never"))
                .isInstanceOf(CacheLoadTimeoutException.class);
    }

    @Test
    void jitterSpreadsTheExpiryTimes() {
        LoadOptions jittered = options.withTtl(Duration.ofSeconds(10)).withJitterPercent(50);
        Set<Long> expiries = new HashSet<>();
        for (int i = 0; i < 20; i++) {
            String key = "jit-" + uniqueKey();
            client.get("events", key, jittered, () -> "x");
            Long millis = template.getExpire("test-stampede:data:events:" + key, TimeUnit.MILLISECONDS);
            assertThat(millis).isBetween(4_000L, 15_000L); // 10 s +/- 50 %, minus a little elapsed time
            expiries.add(millis);
        }

        assertThat(expiries.size()).isGreaterThan(1); // not all entries expire at the same moment
    }

    @Test
    void valueRoundTripsThroughRedis() {
        String key = uniqueKey();
        Event event = new Event("e-1", 120);

        client.get("events", key, options, () -> event);
        Event cached = client.get("events", key, options, () -> new Event("other", 0));

        assertThat(cached).isEqualTo(event);
    }

    @Test
    void valueThatIsNotSerializableIsRejectedClearly() {
        String key = uniqueKey();

        assertThatThrownBy(() -> client.get("events", key, options, Object::new))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Serializable");
    }

    @Test
    void corruptEntryIsTreatedAsAMiss() {
        String key = uniqueKey();
        AtomicInteger loads = new AtomicInteger();
        template.opsForValue().set("test-stampede:data:events:" + key, "garbage");

        assertThat(store.get("events:" + key)).isEmpty();
        String value = client.get("events", key, options, loader(loads, 0));

        assertThat(value).isEqualTo("value-1");
    }
}