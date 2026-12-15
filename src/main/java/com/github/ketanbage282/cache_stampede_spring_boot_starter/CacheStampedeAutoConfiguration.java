package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

import io.micrometer.core.instrument.MeterRegistry;

@AutoConfiguration(afterName = {
        "org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration",
        "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration"
})
@EnableConfigurationProperties(CacheStampedeProperties.class)
@ConditionalOnProperty(prefix = "cache-stampede", name = "enabled",
        havingValue = "true", matchIfMissing = true)
public class CacheStampedeAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public ValueCodec valueCodec() {
        return new JdkValueCodec();
    }

    @Bean
    @ConditionalOnBean(StringRedisTemplate.class)
    @ConditionalOnMissingBean(CacheStore.class)
    public CacheStore cacheStore(StringRedisTemplate redis, CacheStampedeProperties props, ValueCodec codec) {
        return new RedisCacheStore(redis, props.getKeyPrefix(), codec);
    }

    @Bean
    @ConditionalOnMissingBean(CacheMetrics.class)
    public CacheMetrics noopCacheMetrics() {
        return CacheMetrics.NOOP;
    }

    /** Only loaded when Micrometer is on the classpath. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "io.micrometer.core.instrument.MeterRegistry")
    static class MicrometerConfiguration {

        @Bean
        @ConditionalOnMissingBean(CacheMetrics.class)
        public CacheMetrics micrometerCacheMetrics(ObjectProvider<MeterRegistry> registry) {
            MeterRegistry meterRegistry = registry.getIfAvailable();
            return meterRegistry == null
                    ? CacheMetrics.NOOP
                    : new MicrometerCacheMetrics(meterRegistry);
        }
    }

    @Bean
    @ConditionalOnBean(CacheStore.class)
    @ConditionalOnMissingBean
    public StampedeCacheClient stampedeCacheClient(CacheStore store, CacheStampedeProperties props,
                                                   CacheMetrics metrics) {
        return new StampedeCacheClient(store, props, metrics);
    }
}