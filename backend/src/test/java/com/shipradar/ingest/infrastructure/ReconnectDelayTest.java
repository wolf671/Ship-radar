package com.shipradar.ingest.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ReconnectDelayTest {

    @Test
    void startsAt15SecondsAndGrowsTo5Minutes() {
        ReconnectDelay delay = new ReconnectDelay();
        assertThat(Stream.generate(delay::next).limit(7).map(Duration::toSeconds))
                .containsExactly(15L, 30L, 60L, 120L, 240L, 300L, 300L);
        delay.reset();
        assertThat(delay.next()).isEqualTo(Duration.ofSeconds(15));
    }
}
