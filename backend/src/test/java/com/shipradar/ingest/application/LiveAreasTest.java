package com.shipradar.ingest.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.ingest.domain.Area;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class LiveAreasTest {

    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");

    @Test
    void anAreaIsBusyWithTenLiveShipsInAllItsParts() {
        LiveAreas areas = new LiveAreas();
        List<Area> parts = Area.WATCHED.getFirst().split(100);
        areas.heard(parts.get(0), 6, NOW);
        assertThat(areas.busy(18.9, 72.8, NOW)).isFalse();

        areas.heard(parts.get(1), 4, NOW);
        assertThat(areas.busy(18.9, 72.8, NOW)).as("off Mumbai").isTrue();
        assertThat(areas.busy(12, 45, NOW)).as("off Aden").isFalse();
        assertThat(areas.busy(0, -30, NOW)).as("outside all areas").isFalse();
        assertThat(areas.busy(18.9, 72.8, NOW.plusSeconds(601))).as("no answer for 10 minutes").isFalse();
    }
}
