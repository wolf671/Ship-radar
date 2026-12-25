package com.shipradar.risk.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class CircuitBreakerTest {

    private Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final CircuitBreaker breaker = new CircuitBreaker(3, Duration.ofSeconds(30), () -> now);

    private void fail(int times) {
        for (int i = 0; i < times; i++) {
            breaker.failed();
        }
    }

    @Test
    void opensAfterThreeFailuresInARow() {
        fail(2);
        assertThat(breaker.allows()).isTrue();
        breaker.succeeded();
        fail(2);
        assertThat(breaker.allows()).isTrue();
        fail(1);
        assertThat(breaker.allows()).isFalse();
    }

    @Test
    void letsOneCallTryAfterThirtySeconds() {
        fail(3);
        now = now.plusSeconds(29);
        assertThat(breaker.allows()).isFalse();
        now = now.plusSeconds(1);
        assertThat(breaker.allows()).isTrue();
        assertThat(breaker.allows()).as("a second call at the same time").isFalse();

        fail(1);
        now = now.plusSeconds(29);
        assertThat(breaker.allows()).as("after a failed try").isFalse();
        now = now.plusSeconds(1);
        assertThat(breaker.allows()).isTrue();
        breaker.succeeded();
        assertThat(breaker.allows()).isTrue();
        assertThat(breaker.allows()).isTrue();
    }
}
