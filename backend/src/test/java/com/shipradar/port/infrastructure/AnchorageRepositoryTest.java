package com.shipradar.port.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.DatabaseTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DatabaseTest
class AnchorageRepositoryTest {

    @Autowired
    private AnchorageRepository repository;

    @Test
    void areasComeBackAsGeoJson() {
        assertThat(repository.findAreas()).hasSize(12).first().satisfies(area -> {
            assertThat(area.getPortLocode()).isEqualTo("AEJEA");
            assertThat(area.getGeoJson()).startsWith("{\"type\":\"Polygon\"");
            assertThat(area.getSource()).startsWith("Approximate");
        });
    }
}
