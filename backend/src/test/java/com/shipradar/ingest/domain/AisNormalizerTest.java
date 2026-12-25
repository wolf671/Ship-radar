package com.shipradar.ingest.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.common.domain.DataOrigin;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AisNormalizerTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");

    @Test
    void sogNotAvailableBecomesNull() {
        assertThat(AisNormalizer.sog(102.3)).isNull();
        assertThat(AisNormalizer.sog(102.2)).isNull();
        assertThat(AisNormalizer.sog(-1.0)).isNull();
        assertThat(AisNormalizer.sog(0.0)).isZero();
        assertThat(AisNormalizer.sog(12.5)).isEqualTo(12.5);
    }

    @Test
    void cogNotAvailableBecomesNull() {
        assertThat(AisNormalizer.cog(360.0)).isNull();
        assertThat(AisNormalizer.cog(359.9)).isEqualTo(359.9);
        assertThat(AisNormalizer.cog(0.0)).isZero();
    }

    @Test
    void headingNotAvailableBecomesNull() {
        assertThat(position(60, 25, 511, NOW).orElseThrow().heading()).isNull();
        assertThat(position(60, 25, 359, NOW).orElseThrow().heading()).isEqualTo(359);
    }

    @Test
    void positionNotAvailableIsDropped() {
        assertThat(position(91, 25, 0, NOW)).isEmpty();
        assertThat(position(60, 181, 0, NOW)).isEmpty();
        assertThat(position(Double.NaN, 25, 0, NOW)).isEmpty();
        assertThat(position(-90, -180, 0, NOW)).isPresent();
    }

    @Test
    void positionsTooOldOrFromTheFutureAreDropped() {
        assertThat(position(60, 25, 0, NOW.minus(Duration.ofHours(49)))).isEmpty();
        assertThat(position(60, 25, 0, NOW.minus(Duration.ofHours(47)))).isPresent();
        assertThat(position(60, 25, 0, NOW.plus(Duration.ofMinutes(6)))).isEmpty();
    }

    @Test
    void vesselPlaceholdersBecomeNull() {
        VesselStatic vessel = AisNormalizer.vessel(new VesselStatic(1, 0, "NAME@@@", " ", 0, 0.0, 28.0, 0.0,
                "A\u0000B", null, DataOrigin.REPLAY)).orElseThrow();
        assertThat(vessel).isEqualTo(new VesselStatic(1, null, "NAME", null, null, null, 28.0, null, "A B", null,
                DataOrigin.REPLAY));
    }

    private static Optional<PositionReport> position(double lat, double lon, int heading, Instant ts) {
        return AisNormalizer.position(new PositionReport(230000000, ts, lat, lon, 1.0, 1.0, heading, 0,
                DataOrigin.REPLAY), NOW);
    }
}
