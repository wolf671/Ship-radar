package com.shipradar.ingest.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;
import org.junit.jupiter.api.Test;

class AreaTest {

    @Test
    void everyPartFitsAndTogetherTheyCoverTheArea() {
        for (double limit : new double[] {100, 400}) {
            for (Area area : Area.WATCHED) {
                List<Area> parts = area.split(limit);
                assertThat(parts).allSatisfy(part -> assertThat(size(part)).isLessThanOrEqualTo(limit + 1e-9));
                assertThat(parts.stream().mapToDouble(AreaTest::size).sum()).isCloseTo(size(area),
                        offset(1e-9));
                assertThat(parts.getFirst().minLat()).isEqualTo(area.minLat());
                assertThat(parts.getLast().maxLon()).isEqualTo(area.maxLon());
            }
        }
    }

    @Test
    void cutsAcrossTheLongerSide() {
        assertThat(new Area("a", "A", 0, 0, 30, 10).split(100)).extracting(Area::minLat, Area::maxLat)
                .containsExactly(tuple(0.0, 10.0),
                        tuple(10.0, 20.0), tuple(20.0, 30.0));
        assertThat(new Area("a", "A", 0, 0, 10, 10).split(100)).hasSize(1);
    }

    private static double size(Area area) {
        return (area.maxLat() - area.minLat()) * (area.maxLon() - area.minLon());
    }
}
