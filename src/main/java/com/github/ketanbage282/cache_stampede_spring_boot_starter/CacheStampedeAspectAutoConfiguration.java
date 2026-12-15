package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/** Registers the aspect once the cache client exists and AspectJ is on the classpath. */
@AutoConfiguration(after = CacheStampedeAutoConfiguration.class)
@ConditionalOnClass(name = "org.aspectj.lang.ProceedingJoinPoint")
@ConditionalOnProperty(prefix = "cache-stampede", name = "enabled",
        havingValue = "true", matchIfMissing = true)
@ConditionalOnBean(StampedeCacheClient.class)
public class CacheStampedeAspectAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public CacheKeyResolver cacheKeyResolver() {
        return new CacheKeyResolver();
    }

    @Bean
    @ConditionalOnMissingBean
    public StampedeCacheAspect stampedeCacheAspect(StampedeCacheClient client,
                                                   CacheStampedeProperties props, CacheKeyResolver resolver) {
        return new StampedeCacheAspect(client, props, resolver);
    }
}