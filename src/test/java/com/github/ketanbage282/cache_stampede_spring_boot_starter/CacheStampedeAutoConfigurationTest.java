package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class CacheStampedeAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(CacheStampedeAutoConfiguration.class));

    @Test
    void loadsWithDefaults() {
        runner.run(ctx -> {
            assertThat(ctx).hasSingleBean(CacheStampedeProperties.class);
            CacheStampedeProperties props = ctx.getBean(CacheStampedeProperties.class);
            assertThat(props.getKeyPrefix()).isEqualTo("stampede:");
            assertThat(props.getOnStoreFailure()).isEqualTo(StoreFailureMode.FAIL_OPEN);
        });
    }

    @Test
    void canBeDisabled() {
        runner.withPropertyValues("cache-stampede.enabled=false")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(CacheStampedeProperties.class));
    }
}