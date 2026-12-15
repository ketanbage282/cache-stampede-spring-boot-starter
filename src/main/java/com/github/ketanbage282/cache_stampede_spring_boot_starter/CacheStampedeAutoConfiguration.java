package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;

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
    @ConditionalOnBean(CacheStore.class)
    @ConditionalOnMissingBean
    public StampedeCacheClient stampedeCacheClient(CacheStore store, CacheStampedeProperties props) {
        return new StampedeCacheClient(store, props);
    }
}