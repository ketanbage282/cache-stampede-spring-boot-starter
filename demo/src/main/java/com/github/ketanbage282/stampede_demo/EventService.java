package com.github.ketanbage282.stampede_demo;

import java.io.Serializable;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.github.ketanbage282.cache_stampede_spring_boot_starter.StampedeCache;
import com.github.ketanbage282.cache_stampede_spring_boot_starter.StampedeEvict;

@Service
public class EventService {

    /** The "database row". queryNumber shows which database query produced it. */
    public record Event(String id, String name, long queryNumber) implements Serializable {
    }

    private static final Logger log = LoggerFactory.getLogger(EventService.class);
    private static final String QUERY_COUNTER = "demo:db:queries";
    private static final long QUERY_MILLIS = 800; // a slow database query

    private final StringRedisTemplate redis;
    private final String instance;

    public EventService(StringRedisTemplate redis, @Value("${instance.name}") String instance) {
        this.redis = redis;
        this.instance = instance;
    }

    /** The slow query. The counter lives in Redis, so both instances add to the same number. */
    private Event queryDatabase(String id) {
        Long number = redis.opsForValue().increment(QUERY_COUNTER);
        long queryNumber = number == null ? -1 : number;
        log.info("[{}] DATABASE query #{} for event {}", instance, queryNumber, id);
        try {
            Thread.sleep(QUERY_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return new Event(id, "Event " + id, queryNumber);
    }

    /** A typical hand-written cache: check Redis, on a miss query the database and store the result. */
    public Event findUnguarded(String id) {
        String key = "demo:naive:" + id;
        String cached = redis.opsForValue().get(key);
        if (cached != null) {
            return new Event(id, "Event " + id, Long.parseLong(cached));
        }
        Event event = queryDatabase(id);
        redis.opsForValue().set(key, String.valueOf(event.queryNumber()), Duration.ofMinutes(5));
        return event;
    }

    /** The same lookup with the starter: one caller per key, across both instances, queries the database. */
    @StampedeCache(cache = "events", key = "#id", ttl = "5m", jitterPercent = 10, waitTime = "10s")
    public Event findGuarded(String id) {
        return queryDatabase(id);
    }

    @StampedeEvict(cache = "events", key = "#id")
    public void evictGuarded(String id) {
        // the annotation removes the entry after this method returns
    }

    public void evictUnguarded(String id) {
        redis.delete("demo:naive:" + id);
    }

    public long databaseQueries() {
        String value = redis.opsForValue().get(QUERY_COUNTER);
        return value == null ? 0 : Long.parseLong(value);
    }

    public void resetQueryCounter() {
        redis.delete(QUERY_COUNTER);
    }
}