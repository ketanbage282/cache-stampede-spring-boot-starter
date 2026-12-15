package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@AutoConfiguration
@EnableConfigurationProperties(CacheStampedeProperties.class)
@ConditionalOnProperty(prefix = "cache-stampede", name = "enabled",
        havingValue = "true", matchIfMissing = true)
public class CacheStampedeAutoConfiguration {
}