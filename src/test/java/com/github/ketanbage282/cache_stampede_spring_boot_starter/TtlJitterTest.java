package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class TtlJitterTest {

    private static final Duration TEN_SECONDS = Duration.ofSeconds(10);

    @Test
    void zeroPercentKeepsTheTtl() {
        assertThat(TtlJitter.apply(TEN_SECONDS, 0, 0.3)).isEqualTo(TEN_SECONDS);
    }

    @Test
    void lowestDrawGivesMinusJitterPercent() {
        assertThat(TtlJitter.apply(TEN_SECONDS, 20, 0.0)).isEqualTo(Duration.ofSeconds(8));
    }

    @Test
    void middleDrawKeepsTheTtl() {
        assertThat(TtlJitter.apply(TEN_SECONDS, 20, 0.5)).isEqualTo(TEN_SECONDS);
    }

    @Test
    void highestDrawGivesPlusJitterPercent() {
        assertThat(TtlJitter.apply(TEN_SECONDS, 20, 0.999999).toMillis()).isBetween(11_990L, 12_000L);
    }

    @Test
    void resultIsNeverBelowOneMillisecond() {
        assertThat(TtlJitter.apply(Duration.ofMillis(1), 100, 0.0)).isEqualTo(Duration.ofMillis(1));
    }
}