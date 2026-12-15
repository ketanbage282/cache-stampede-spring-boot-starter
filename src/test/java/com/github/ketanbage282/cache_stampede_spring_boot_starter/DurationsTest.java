package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class DurationsTest {

    private static final Duration FALLBACK = Duration.ofSeconds(7);

    @Test
    void parsesSeconds() {
        assertThat(Durations.parse("2s", FALLBACK)).isEqualTo(Duration.ofSeconds(2));
    }

    @Test
    void parsesMillisecondsMinutesAndHours() {
        assertThat(Durations.parse("500ms", FALLBACK)).isEqualTo(Duration.ofMillis(500));
        assertThat(Durations.parse("3m", FALLBACK)).isEqualTo(Duration.ofMinutes(3));
        assertThat(Durations.parse("1h", FALLBACK)).isEqualTo(Duration.ofHours(1));
    }

    @Test
    void parsesIso8601() {
        assertThat(Durations.parse("PT1M30S", FALLBACK)).isEqualTo(Duration.ofSeconds(90));
    }

    @Test
    void blankOrNullUsesTheFallback() {
        assertThat(Durations.parse("", FALLBACK)).isEqualTo(FALLBACK);
        assertThat(Durations.parse(null, FALLBACK)).isEqualTo(FALLBACK);
    }

    @Test
    void invalidValueIsRejected() {
        assertThatThrownBy(() -> Durations.parse("soon", FALLBACK))
                .isInstanceOf(IllegalArgumentException.class);
    }
}