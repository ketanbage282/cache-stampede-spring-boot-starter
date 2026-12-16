# cache-stampede-spring-boot-starter

[![CI](https://github.com/ketanbage282/cache-stampede-spring-boot-starter/actions/workflows/ci.yml/badge.svg)](https://github.com/ketanbage282/cache-stampede-spring-boot-starter/actions/workflows/ci.yml)
[![](https://jitpack.io/v/ketanbage282/cache-stampede-spring-boot-starter.svg)](https://jitpack.io/#ketanbage282/cache-stampede-spring-boot-starter)

Stampede-safe caching for Spring Boot with a single annotation, backed by Redis.

> **Status: v0.1.0.** First release. Single-flight loading, TTL jitter, negative caching, eviction, failure modes and metrics are implemented and covered by tests, including the two-instance demo.
## Why

When a hot cache entry expires, every request that arrives before it is reloaded misses and hits the database at once. Many entries cached with the same TTL expire together, and requests for keys that don't exist miss every time. Spring's `@Cacheable(sync = true)` only coordinates inside one JVM, so with several instances you still get one load per instance.

This starter makes **one caller per key, across all instances,** load the value while the others wait for it, spreads expiry times with jitter, and caches "not found" answers briefly.

## Install (JitPack)

```xml
<repositories>
  <repository>
    <id>jitpack.io</id>
    <url>https://jitpack.io</url>
  </repository>
</repositories>

<dependency>
  <groupId>com.github.ketanbage282</groupId>
  <artifactId>cache-stampede-spring-boot-starter</artifactId>
  <version>v0.1.0</version>
</dependency>
```

Your app needs Spring Data Redis and a running Redis.

To remove an entry after an update, use `@StampedeEvict`. It runs after the method returns successfully:

## Usage

```java
@StampedeEvict(cache = "events", key = "#eventId")
public void updateEvent(String eventId, EventUpdate update) { ... }
```

`Optional` return types are supported: the content is cached, and an empty `Optional` is cached as a short-lived marker. `void` methods are rejected. The aspect runs before `@Transactional`, so a cache read happens before a transaction opens and an eviction happens after it commits.

Parameter names are available in the key expression (`#eventId`, and also `#p0` and `#a0`). Compile with `-parameters` (the default with `spring-boot-starter-parent`). Use the annotations on public methods of a Spring bean, called from another bean. Calls from inside the same class are not intercepted.

| Attribute | Meaning |
|---|---|
| `cache` | Logical cache name |
| `key` | SpEL expression for the cache key |
| `ttl` | How long a value stays cached |
| `jitterPercent` | Random spread of the TTL, so entries do not expire together |
| `cacheNulls` / `nullTtl` | Cache a `null` result briefly |
| `waitTime` | How long to wait for another caller's load |

Cached values must be `Serializable` (see Limitations). Use the annotation on a public method of a Spring bean, called from another bean.

## Demo

[`demo/`](demo) runs two instances of a small events API against one Redis. 200 requests hit an uncached event at the same moment, first through a typical hand-written cache and then through `@StampedeCache`. A counter in Redis counts the real "database" queries from both instances.

| | Database queries for 200 concurrent requests |
|---|---|
| Hand-written cache | well over 100 |
| `@StampedeCache` | 1 |

```powershell
docker compose up -d
$env:SERVER_PORT = "8081"; $env:INSTANCE_NAME = "A"; .\mvnw.cmd -f demo/pom.xml spring-boot:run
```

In a second terminal, the same with `8082` and `B`. In a third:

```powershell
cd demo
.\demo.ps1
```

## Behaviour

| Case | Result |
|---|---|
| Value is cached | Returned without calling the method |
| Not cached, nobody is loading it | This caller loads it, caches it and returns it |
| Not cached, another caller is loading it | Waits for that value, then returns it |
| The wait times out | Loads it itself (`on-wait-timeout: LOAD`) or throws (`FAIL`) |
| The method returns `null` | A null marker is cached for `nullTtl` |
| The method throws | Nothing is cached and the exception propagates |
| Redis unavailable | The method is called directly (`FAIL_OPEN`) or an exception is thrown (`FAIL_CLOSED`) |

## Errors

| Exception | When | Status in Spring MVC |
|---|---|---|
| `CacheLoadTimeoutException` | Waiting for another caller's load timed out (`on-wait-timeout: FAIL`) | `503` |
| `CacheStoreException` | Redis could not be reached (`on-store-failure: FAIL_CLOSED`) | `503` |

Both are public, so an application can map them differently with its own `@ExceptionHandler`. Exceptions thrown by your own method are never wrapped or cached.

## Metrics

If Micrometer is on the classpath and a `MeterRegistry` bean exists, the starter publishes:

| Metric | Tag | Values |
|---|---|---|
| `cache.stampede.requests` | `outcome` | `hit`, `negative_hit`, `loaded`, `waited`, `wait_timeout`, `load_error`, `store_unavailable` |
| `cache.stampede.loads` | `result` | `success`, `error` (one per real call of your method) |
| `cache.stampede.load.time` | `result` | timer for your method |
| `cache.stampede.store.errors` | `operation` | `read`, `lock`, `write`, `evict`, `unlock` |

`cache.stampede.loads` is the one to watch: under a stampede it stays at one per key. Without Micrometer the starter runs normally and records nothing.

## When Redis is down

| Operation | `FAIL_OPEN` (default) | `FAIL_CLOSED` |
|---|---|---|
| Read or claim the load lock | Calls your method without the cache | Throws `CacheStoreException` |
| Write the loaded value | Returns the value, logs a warning | Returns the value, logs a warning |
| Evict an entry | Logs a warning, the entry stays until its TTL | Throws `CacheStoreException` |

With `FAIL_OPEN` and Redis down, every request reaches your database. A cache outage can therefore become a database load problem.

## Configuration

```yaml
cache-stampede:
  enabled: true
  key-prefix: "stampede:"
  default-ttl: 10m
  default-jitter-percent: 10
  default-null-ttl: 30s
  default-wait-time: 5s
  load-lease: 30s
  on-store-failure: FAIL_OPEN
  on-wait-timeout: LOAD
```

## How it works

1. Read the entry from Redis. If it is there, return it.
2. On a miss, try to claim a short load lock with `SET NX PX`. The winner calls the method, writes the value with a jittered TTL and releases the lock (token-checked, with Lua).
3. The other callers poll the cache until the value appears, up to `waitTime`.
4. A `null` result is stored as a marker with its own short TTL.

- One Redis instance, not Redlock.
- Cached values use JDK serialization by default, so they must implement `Serializable`. The codec is a replaceable bean.
- If a load runs longer than `load-lease`, a second caller may load the same key.
- Cached data can be stale for up to `ttl`. Include the user in the key for per-user data.
- With `FAIL_OPEN` and Redis down, every request reaches your database.
- No early refresh yet: when an entry expires, callers wait for the reload.

## Roadmap

- [x] Cache core (read, single-flight load, jittered TTL)
- [x] `@StampedeCache` aspect
- [x] Negative caching, eviction
- [x] Failure modes and metrics
- [x] Demo app
- [x] v0.1.0 release

Planned for later: early refresh (stale-while-revalidate), an in-JVM (L1) cache, pluggable serializers.
## Requirements

Java 17+, Spring Boot 4.x, Redis 6+.

## License

MIT