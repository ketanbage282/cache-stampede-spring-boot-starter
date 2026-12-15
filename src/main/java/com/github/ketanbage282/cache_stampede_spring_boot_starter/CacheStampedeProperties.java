package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.Ordered;

@ConfigurationProperties(prefix = "cache-stampede")
public class CacheStampedeProperties {

    private boolean enabled = true;
    private String keyPrefix = "stampede:";
    private Duration defaultTtl = Duration.ofMinutes(10);
    private int defaultJitterPercent = 10;
    private Duration defaultNullTtl = Duration.ofSeconds(30);
    private Duration defaultWaitTime = Duration.ofSeconds(5);
    private Duration loadLease = Duration.ofSeconds(30);
    private StoreFailureMode onStoreFailure = StoreFailureMode.FAIL_OPEN;
    private WaitTimeoutMode onWaitTimeout = WaitTimeoutMode.LOAD;
    private int order = Ordered.HIGHEST_PRECEDENCE + 200;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public String getKeyPrefix() { return keyPrefix; }
    public void setKeyPrefix(String keyPrefix) { this.keyPrefix = keyPrefix; }

    public Duration getDefaultTtl() { return defaultTtl; }
    public void setDefaultTtl(Duration defaultTtl) { this.defaultTtl = defaultTtl; }

    public int getDefaultJitterPercent() { return defaultJitterPercent; }
    public void setDefaultJitterPercent(int defaultJitterPercent) { this.defaultJitterPercent = defaultJitterPercent; }

    public Duration getDefaultNullTtl() { return defaultNullTtl; }
    public void setDefaultNullTtl(Duration defaultNullTtl) { this.defaultNullTtl = defaultNullTtl; }

    public Duration getDefaultWaitTime() { return defaultWaitTime; }
    public void setDefaultWaitTime(Duration defaultWaitTime) { this.defaultWaitTime = defaultWaitTime; }

    public Duration getLoadLease() { return loadLease; }
    public void setLoadLease(Duration loadLease) { this.loadLease = loadLease; }

    public StoreFailureMode getOnStoreFailure() { return onStoreFailure; }
    public void setOnStoreFailure(StoreFailureMode onStoreFailure) { this.onStoreFailure = onStoreFailure; }

    public WaitTimeoutMode getOnWaitTimeout() { return onWaitTimeout; }
    public void setOnWaitTimeout(WaitTimeoutMode onWaitTimeout) { this.onWaitTimeout = onWaitTimeout; }

    public int getOrder() { return order; }
    public void setOrder(int order) { this.order = order; }
}