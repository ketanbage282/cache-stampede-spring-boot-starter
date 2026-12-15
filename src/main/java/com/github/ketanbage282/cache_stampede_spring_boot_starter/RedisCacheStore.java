package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

/**
 * Redis layout:
 *   {prefix}data:{key}  ->  "V|softExpiry|base64(value)"  or  "N|softExpiry"  (null marker)
 *   {prefix}load:{key}  ->  owner token of the caller that is loading the value
 */
public class RedisCacheStore implements CacheStore {

    private static final Logger log = LoggerFactory.getLogger(RedisCacheStore.class);

    // Delete the load lock only if its value is still my token. Runs atomically inside Redis.
    private static final DefaultRedisScript<Long> UNLOCK = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then
              return redis.call('DEL', KEYS[1])
            end
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;
    private final String keyPrefix;
    private final ValueCodec codec;

    public RedisCacheStore(StringRedisTemplate redis, String keyPrefix, ValueCodec codec) {
        this.redis = redis;
        this.keyPrefix = keyPrefix;
        this.codec = codec;
    }

    private String dataKey(String key) {
        return keyPrefix + "data:" + key;
    }

    private String loadKey(String key) {
        return keyPrefix + "load:" + key;
    }

    @Override
    public Optional<CacheEntry> get(String key) {
        String raw = redis.opsForValue().get(dataKey(key)); // a Redis failure propagates from here
        if (raw == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(decode(raw));
        } catch (RuntimeException e) {
            // Corrupt entry, or a class that changed after a deploy. Treat it as a miss so it gets rewritten.
            log.warn("Ignoring unreadable cache entry '{}'", key, e);
            return Optional.empty();
        }
    }

    @Override
    public void put(String key, CacheEntry entry, Duration ttl) {
        redis.opsForValue().set(dataKey(key), encode(entry), ttl);
    }

    @Override
    public void evict(String key) {
        redis.delete(dataKey(key));
    }

    @Override
    public Optional<String> tryLockLoad(String key, Duration lease) {
        String token = UUID.randomUUID().toString();
        // One atomic command: set the lock only if it does not exist, with an expiry.
        Boolean acquired = redis.opsForValue().setIfAbsent(loadKey(key), token, lease);
        return Boolean.TRUE.equals(acquired) ? Optional.of(token) : Optional.empty();
    }

    @Override
    public boolean unlockLoad(String key, String token) {
        Long deleted = redis.execute(UNLOCK, List.of(loadKey(key)), token);
        return Long.valueOf(1).equals(deleted);
    }

    private String encode(CacheEntry entry) {
        if (entry.nullValue()) {
            return "N|" + entry.softExpiresAtMillis();
        }
        String payload = Base64.getEncoder().encodeToString(codec.encode(entry.value()));
        return "V|" + entry.softExpiresAtMillis() + "|" + payload;
    }

    private CacheEntry decode(String raw) {
        String[] parts = raw.split("\\|", 3);
        long softExpiresAt = Long.parseLong(parts[1]);
        if ("N".equals(parts[0])) {
            return CacheEntry.nullEntry(softExpiresAt);
        }
        if ("V".equals(parts[0])) {
            return CacheEntry.of(codec.decode(Base64.getDecoder().decode(parts[2])), softExpiresAt);
        }
        throw new IllegalStateException("Unknown cache entry format");
    }
}