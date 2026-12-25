package com.damianp.hookstream.retry;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BackoffPolicyTest {

    private final BackoffPolicy noJitter = new BackoffPolicy(Duration.ofSeconds(10), 2.0, Duration.ofMinutes(5), 0.0);

    @Test
    void delayGrowsExponentially() {
        assertThat(noJitter.delayFor(1, 0.5)).isEqualTo(Duration.ofSeconds(10));
        assertThat(noJitter.delayFor(2, 0.5)).isEqualTo(Duration.ofSeconds(20));
        assertThat(noJitter.delayFor(3, 0.5)).isEqualTo(Duration.ofSeconds(40));
        assertThat(noJitter.delayFor(4, 0.5)).isEqualTo(Duration.ofSeconds(80));
    }

    @Test
    void delayIsCappedAtMax() {
        assertThat(noJitter.delayFor(10, 0.5)).isEqualTo(Duration.ofMinutes(5));
        assertThat(noJitter.delayFor(50, 0.5)).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void jitterStaysWithinBounds() {
        BackoffPolicy policy = new BackoffPolicy(Duration.ofSeconds(10), 2.0, Duration.ofHours(1), 0.2);

        assertThat(policy.delayFor(1, 0.0)).isEqualTo(Duration.ofSeconds(8));
        assertThat(policy.delayFor(1, 0.5)).isEqualTo(Duration.ofSeconds(10));
        assertThat(policy.delayFor(1, 0.9999)).isBetween(Duration.ofMillis(11_990), Duration.ofSeconds(12));
    }

    @Test
    void invalidArgumentsAreRejected() {
        assertThatThrownBy(() -> noJitter.delayFor(0, 0.5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BackoffPolicy(Duration.ofSeconds(1), 0.5, Duration.ofSeconds(5), 0.0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BackoffPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(5), 1.0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
