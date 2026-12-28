package com.shipradar.ingest.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class CallLimitTest {

    private static final Instant START = Instant.parse("2026-12-26T10:00:00Z");

    @Test
    void neverMoreCallsPerMinuteThanAllowed() {
        CallLimit limit = new CallLimit(20);
        for (int i = 0; i < 20; i++) {
            assertThat(limit.take(true, START.plusSeconds(i))).isZero();
        }
        assertThat(limit.take(true, START.plusSeconds(20))).as("until the first call is over a minute old")
                .isEqualTo(Duration.ofSeconds(41));
        assertThat(limit.take(false, START.plusSeconds(20))).as("not an area").isZero();
        assertThat(limit.take(true, START.plusSeconds(61))).isZero();
        assertThat(limit.take(true, START.plusSeconds(61))).isEqualTo(Duration.ofSeconds(1));
    }

    @Test
    void allKindsShareTheTotal() {
        CallLimit limit = new CallLimit(60);
        for (int i = 0; i < CallLimit.CALLS; i++) {
            assertThat(limit.take(i % 2 == 0, START)).isZero();
        }
        assertThat(limit.take(false, START)).isPositive();
        assertThat(limit.take(true, START)).isPositive();
    }

    @Test
    void nothingPassesWhileBlocked() {
        CallLimit limit = new CallLimit(20);
        limit.block(Duration.ofMinutes(5), START);
        limit.block(Duration.ofSeconds(15), START);

        assertThat(limit.take(false, START.plusSeconds(60))).isEqualTo(Duration.ofMinutes(4));
        assertThat(limit.take(true, START.plus(Duration.ofMinutes(5)))).isZero();
    }
}
