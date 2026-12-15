package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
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

class StampedeCacheAspectTest {

    static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static {
        REDIS.start();
    }

    public record Event(String id, int version) implements Serializable {
    }

    public static class EventService {

        private final AtomicInteger loads = new AtomicInteger();

        // Spring wraps this bean in a proxy. Read the counter through this method,
        // never through the field, because a field read on a proxy does not reach the real object.
        public int loads() {
            return loads.get();
        }

        @StampedeCache(cache = "events", key = "#id", jitterPercent = 0)
        public Event find(String id) {
            return new Event(id, loads.incrementAndGet());
        }

        @StampedeCache(cache = "slow-events", key = "#id", jitterPercent = 0, waitTime = "10s")
        public Event slowFind(String id) throws InterruptedException {
            int n = loads.incrementAndGet();
            Thread.sleep(300);
            return new Event(id, n);
        }

        @StampedeCache(cache = "short", key = "#id", ttl = "400ms", jitterPercent = 0)
        public Event shortLived(String id) {
            return new Event(id, loads.incrementAndGet());
        }

        @StampedeCache(cache = "missing", key = "#id")
        public Event findMissing(String id) {
            loads.incrementAndGet();
            return null;
        }

        @StampedeCache(cache = "optional", key = "#id")
        public Optional<Event> findOptional(String id) {
            int n = loads.incrementAndGet();
            return id.startsWith("ok") ? Optional.of(new Event(id, n)) : Optional.empty();
        }

        @StampedeCache(cache = "failing", key = "#id")
        public Event failing(String id) {
            loads.incrementAndGet();
            throw new IllegalStateException("boom");
        }

        @StampedeCache(cache = "void", key = "#id")
        public void voidMethod(String id) {
        }

        @StampedeEvict(cache = "events", key = "#id")
        public void update(String id) {
        }
    }

    @Configuration
    @EnableAspectJAutoProxy
    static class TestConfig {

        @Bean
        LettuceConnectionFactory connectionFactory() {
            return new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
        }

        @Bean
        StringRedisTemplate stringRedisTemplate(LettuceConnectionFactory factory) {
            return new StringRedisTemplate(factory);
        }

        @Bean
        EventService eventService() {
            return new EventService();
        }
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfig.class)
            .withConfiguration(AutoConfigurations.of(
                    CacheStampedeAutoConfiguration.class,
                    CacheStampedeAspectAutoConfiguration.class));

    private static String uniqueId() {
        return UUID.randomUUID().toString();
    }

    @Test
    void secondCallIsServedFromTheCache() {
        runner.run(ctx -> {
            EventService service = ctx.getBean(EventService.class);
            String id = uniqueId();

            Event first = service.find(id);
            Event second = service.find(id);

            assertThat(second).isEqualTo(first);
            assertThat(service.loads()).isEqualTo(1);
        });
    }

    @Test
    void differentArgumentsAreCachedSeparately() {
        runner.run(ctx -> {
            EventService service = ctx.getBean(EventService.class);

            service.find(uniqueId());
            service.find(uniqueId());

            assertThat(service.loads()).isEqualTo(2);
        });
    }

    @Test
    void twentyConcurrentCallsLoadOnce() {
        runner.run(ctx -> {
            EventService service = ctx.getBean(EventService.class);
            String id = uniqueId();
            int threads = 20;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Event>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return service.slowFind(id);
                }));
            }
            start.countDown();

            Set<Event> results = new HashSet<>();
            for (Future<Event> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            pool.shutdown();

            assertThat(service.loads()).isEqualTo(1);
            assertThat(results).hasSize(1); // every caller got the same event
        });
    }

    @Test
    void nullResultIsCachedAsAMarker() {
        runner.run(ctx -> {
            EventService service = ctx.getBean(EventService.class);
            String id = uniqueId();

            assertThat(service.findMissing(id)).isNull();
            assertThat(service.findMissing(id)).isNull();

            assertThat(service.loads()).isEqualTo(1);
        });
    }

    @Test
    void optionalWithAValueIsCached() {
        runner.run(ctx -> {
            EventService service = ctx.getBean(EventService.class);
            String id = "ok-" + uniqueId();

            Optional<Event> first = service.findOptional(id);
            Optional<Event> second = service.findOptional(id);

            assertThat(first).isPresent();
            assertThat(second).isEqualTo(first);
            assertThat(service.loads()).isEqualTo(1);
        });
    }

    @Test
    void emptyOptionalIsCachedToo() {
        runner.run(ctx -> {
            EventService service = ctx.getBean(EventService.class);
            String id = "none-" + uniqueId();

            assertThat(service.findOptional(id)).isEmpty();
            assertThat(service.findOptional(id)).isEmpty();

            assertThat(service.loads()).isEqualTo(1);
        });
    }

    @Test
    void evictAnnotationForcesAReload() {
        runner.run(ctx -> {
            EventService service = ctx.getBean(EventService.class);
            String id = uniqueId();

            Event before = service.find(id);
            service.update(id);
            Event after = service.find(id);

            assertThat(before.version()).isEqualTo(1);
            assertThat(after.version()).isEqualTo(2);
            assertThat(service.loads()).isEqualTo(2);
        });
    }

    @Test
    void failingMethodIsNotCached() {
        runner.run(ctx -> {
            EventService service = ctx.getBean(EventService.class);
            String id = uniqueId();

            assertThatThrownBy(() -> service.failing(id)).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> service.failing(id)).isInstanceOf(IllegalStateException.class);

            assertThat(service.loads()).isEqualTo(2);
        });
    }

    @Test
    void voidMethodIsRejectedWithAClearMessage() {
        runner.run(ctx -> {
            EventService service = ctx.getBean(EventService.class);

            assertThatThrownBy(() -> service.voidMethod(uniqueId()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("void");
        });
    }

    @Test
    void ttlFromTheAnnotationIsUsed() {
        runner.run(ctx -> {
            EventService service = ctx.getBean(EventService.class);
            String id = uniqueId();

            service.shortLived(id);
            Thread.sleep(800); // longer than the 400 ms ttl
            service.shortLived(id);

            assertThat(service.loads()).isEqualTo(2);
        });
    }
}