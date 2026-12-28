package com.shipradar.ingest.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shipradar.DatabaseTest;
import com.shipradar.common.infrastructure.Rows;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@DatabaseTest
class SimClockTest {

    @Autowired
    private SimClock clock;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void runsFasterThanTheRealClock() {
        Instant real = Instant.parse("2026-12-26T10:00:00Z");
        Instant simulated = Instant.parse("2027-02-01T00:00:00Z");
        SimClock fast = new SimClock(real, simulated, 10);

        assertThat(fast.at(real)).isEqualTo(simulated);
        assertThat(fast.at(real.plus(Duration.ofHours(1)))).isEqualTo(simulated.plus(Duration.ofHours(10)));
        assertThat(fast.at(real.minusMillis(500))).isEqualTo(simulated.minusSeconds(5));
        assertThatThrownBy(() -> new SimClock(real, simulated, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theDatabaseShowsTheSameTime() {
        assertThat(clock.speedup()).isEqualTo(10);
        // Also across the change to summer time and long before the clock started
        for (Duration distance : List.of(Duration.ZERO, Duration.ofMillis(1234), Duration.ofDays(-30), Duration.ofDays(200))) {
            Instant time = clock.real().plus(distance);
            assertThat(vesselTime("SIMULATED", time)).as("%s", distance).isEqualTo(clock.at(time));
            for (String origin : List.of("LIVE_DIGITRAFFIC", "REPLAY", "SYNTHETIC")) {
                assertThat(vesselTime(origin, time)).as(origin).isEqualTo(time);
            }
        }
    }

    private Instant vesselTime(String origin, Instant time) {
        return jdbc.sql("SELECT fn_vessel_time(?, ?) AS t").params(origin, time.atOffset(ZoneOffset.UTC))
                .query((rs, row) -> Rows.instant(rs, "t")).single();
    }
}
