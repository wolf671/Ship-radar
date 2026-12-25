package com.shipradar.ingest.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class AisEtaTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");

    @Test
    void decodesMonthDayHourAndMinute() {
        assertThat(AisEta.decode(733376, Instant.parse("2026-10-20T00:00:00Z"))).isEqualTo("2026-11-06T03:00:00Z");
    }

    @Test
    void anEtaThatHasPassedStaysInThePast() {
        assertThat(AisEta.decode(eta(12, 24, 18, 30), NOW)).isEqualTo("2026-12-24T18:30:00Z");
        assertThat(AisEta.decode(733376, NOW)).isEqualTo("2026-11-06T03:00:00Z");
    }

    @Test
    void theYearChangesAroundNewYear() {
        assertThat(AisEta.decode(eta(1, 2, 6, 0), NOW)).isEqualTo("2027-01-02T06:00:00Z");
        assertThat(AisEta.decode(eta(12, 30, 6, 0), Instant.parse("2027-01-01T00:00:00Z")))
                .isEqualTo("2026-12-30T06:00:00Z");
    }

    @Test
    void anyMissingPartMeansNotAvailable() {
        assertThat(AisEta.decode(eta(0, 6, 3, 0), NOW)).isNull();
        assertThat(AisEta.decode(eta(11, 0, 3, 0), NOW)).isNull();
        assertThat(AisEta.decode(eta(11, 6, 24, 0), NOW)).isNull();
        assertThat(AisEta.decode(eta(11, 6, 3, 60), NOW)).isNull();
        assertThat(AisEta.decode(0, NOW)).isNull();
    }

    @Test
    void impossibleDatesAreNotAvailable() {
        assertThat(AisEta.decode(eta(2, 30, 3, 0), NOW)).isNull();
        assertThat(AisEta.decode(eta(15, 6, 3, 0), NOW)).isNull();
        assertThat(AisEta.decode(eta(2, 29, 3, 0), Instant.parse("2027-12-01T00:00:00Z")))
                .isEqualTo("2028-02-29T03:00:00Z");
    }

    private static int eta(int month, int day, int hour, int minute) {
        return month << 16 | day << 11 | hour << 6 | minute;
    }
}
