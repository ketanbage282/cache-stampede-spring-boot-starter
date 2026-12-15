package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.Optional;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.Ordered;

@Aspect
public class StampedeCacheAspect implements Ordered {

    private final StampedeCacheClient client;
    private final CacheStampedeProperties props;
    private final CacheKeyResolver resolver;

    public StampedeCacheAspect(StampedeCacheClient client, CacheStampedeProperties props,
                               CacheKeyResolver resolver) {
        this.client = client;
        this.props = props;
        this.resolver = resolver;
    }

    @Around("@annotation(stampedeCache)")
    public Object cache(ProceedingJoinPoint joinPoint, StampedeCache stampedeCache) throws Throwable {
        Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();
        Class<?> returnType = method.getReturnType();
        if (returnType == void.class || returnType == Void.class) {
            throw new IllegalStateException("@StampedeCache cannot be used on the void method '"
                    + method.getName() + "'. There is no value to cache.");
        }
        String cacheName = requireName(stampedeCache.cache());
        String key = resolver.resolve(stampedeCache.key(), method, joinPoint.getArgs(), joinPoint.getTarget());
        LoadOptions options = options(stampedeCache);
        boolean optional = returnType == Optional.class;

        // Optional is not Serializable, so cache its content and rewrap it on the way out.
        Loader<Object> loader = () -> {
            Object result = joinPoint.proceed();
            if (optional) {
                return result == null ? null : ((Optional<?>) result).orElse(null);
            }
            return result;
        };

        Object value = client.getOrLoad(cacheName, key, options, loader);
        return optional ? Optional.ofNullable(value) : value;
    }

    @AfterReturning("@annotation(stampedeEvict)")
    public void evict(JoinPoint joinPoint, StampedeEvict stampedeEvict) {
        Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();
        String cacheName = requireName(stampedeEvict.cache());
        String key = resolver.resolve(stampedeEvict.key(), method, joinPoint.getArgs(), joinPoint.getTarget());
        client.evict(cacheName, key);
    }

    private LoadOptions options(StampedeCache annotation) {
        Duration ttl = Durations.parse(annotation.ttl(), props.getDefaultTtl());
        int jitter = annotation.jitterPercent() >= 0 ? annotation.jitterPercent() : props.getDefaultJitterPercent();
        Duration nullTtl = Durations.parse(annotation.nullTtl(), props.getDefaultNullTtl());
        Duration waitTime = Durations.parse(annotation.waitTime(), props.getDefaultWaitTime());
        return new LoadOptions(ttl, jitter, annotation.cacheNulls(), nullTtl, waitTime, Duration.ZERO);
    }

    private static String requireName(String cacheName) {
        if (cacheName == null || cacheName.isBlank()) {
            throw new IllegalArgumentException("The cache name must not be empty");
        }
        return cacheName;
    }

    @Override
    public int getOrder() {
        return props.getOrder();
    }
}