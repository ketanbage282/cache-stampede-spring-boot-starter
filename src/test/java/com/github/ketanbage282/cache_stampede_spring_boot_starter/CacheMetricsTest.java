package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class CacheMetricsTest {

    static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static {
        REDIS.start();
    }

    public record Event(String id, int version) implements Serializable {
    }

    public static class EventService {

        private final AtomicInteger loads = new AtomicInteger();

        public int loads() {
            return loads.get();
        }

        @StampedeCache(cache = "events", key = "#id", jitterPercent = 0, waitTime = "10s")
        public Event find(String id) throws InterruptedException {
            int n = loads.incrementAndGet();
            Thread.sleep(300);
            return new Event(id, n);
        }

        @StampedeCache(cache = "missing", key = "#id")
        public Event findMissing(String id) {
            loads.incrementAndGet();
            return null;
        }
    }

    @Configuration
    @EnableAspectJAutoProxy
    static class Config {

        @Bean
        LettuceConnectionFactory connectionFactory() {
            return new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
        }

        @Bean
        StringRedisTemplate stringRedisTemplate(LettuceConnectionFactory factory) {
            return new StringRedisTemplate(factory);
        }

        @Bean
        SimpleMeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }

        @Bean
        EventService eventService() {
            return new EventService();
        }
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Config.class)
            .withConfiguration(AutoConfigurations.of(
                    CacheStampedeAutoConfiguration.class,
                    CacheStampedeAspectAutoConfiguration.class));

    private static String uniqueId() {
        return UUID.randomUUID().toString();
    }

    private static double requests(SimpleMeterRegistry registry, String outcome) {
        return registry.counter("cache.stampede.requests", "outcome", outcome).count();
    }

    private static double loads(SimpleMeterRegistry registry, String result) {
        return registry.counter("cache.stampede.loads", "result", result).count();
    }

    @Test
    void aLoadAndAHitAreCounted() {
        runner.run(ctx -> {
            EventService service = ctx.getBean(EventService.class);
            SimpleMeterRegistry registry = ctx.getBean(SimpleMeterRegistry.class);
            String id = uniqueId();

            service.find(id);
            service.find(id);

            assertThat(requests(registry, "loaded")).isEqualTo(1.0);
            assertThat(requests(registry, "hit")).isEqualTo(1.0);
            assertThat(loads(registry, "success")).isEqualTo(1.0);
            assertThat(registry.timer("cache.stampede.load.time", "result", "success").count()).isEqualTo(1);
        });
    }

    @Test
    void twentyConcurrentCallsCauseOneLoad() {
        runner.run(ctx -> {
            EventService service = ctx.getBean(EventService.class);
            SimpleMeterRegistry registry = ctx.getBean(SimpleMeterRegistry.class);
            String id = uniqueId();
            int threads = 20;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Event>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return service.find(id);
                }));
            }
            start.countDown();
            for (Future<Event> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
            pool.shutdown();

            assertThat(loads(registry, "success")).isEqualTo(1.0);   // the stampede proof
            assertThat(requests(registry, "loaded")).isEqualTo(1.0);
            assertThat(requests(registry, "hit") + requests(registry, "waited")).isEqualTo(19.0);
            assertThat(requests(registry, "wait_timeout")).isZero();
            assertThat(service.loads()).isEqualTo(1);
        });
    }

    @Test
    void aNullResultIsLoadedOnceAndThenCountedAsANegativeHit() {
        runner.run(ctx -> {
            EventService service = ctx.getBean(EventService.class);
            SimpleMeterRegistry registry = ctx.getBean(SimpleMeterRegistry.class);
            String id = uniqueId();

            service.findMissing(id);
            service.findMissing(id);

            assertThat(requests(registry, "loaded")).isEqualTo(1.0);
            assertThat(requests(registry, "negative_hit")).isEqualTo(1.0);
        });
    }
}