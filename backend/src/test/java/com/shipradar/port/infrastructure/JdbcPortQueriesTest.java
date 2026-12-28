package com.shipradar.port.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.DatabaseTest;
import com.shipradar.common.domain.DataOrigin;
import com.shipradar.port.api.CongestionDay;
import com.shipradar.port.api.WaitingVessel;
import com.shipradar.port.application.PortQueries;
import com.shipradar.signal.api.Signal;
import com.shipradar.signal.application.SignalQueries;
import com.shipradar.signal.domain.SignalType;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

@DatabaseTest
@Transactional
class JdbcPortQueriesTest {

    @Autowired
    private PortQueries ports;

    @Autowired
    private SignalQueries signals;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void waitingVesselsAreSlowAndInsideTheAnchorage() {
        jdbc.sql("INSERT INTO vessel (mmsi, data_origin) VALUES (1, 'REPLAY'), (2, 'REPLAY'), (3, 'REPLAY')").update();
        jdbc.sql("""
                INSERT INTO vessel_position (mmsi, ts, lat, lon, sog, data_origin)
                SELECT v.mmsi, now(), ST_Y(c.p) + v.north, ST_X(c.p), v.sog, 'REPLAY'
                FROM (SELECT ST_Centroid(geom::geometry) p FROM anchorage WHERE port_locode = 'INNSA' LIMIT 1) c,
                     (VALUES (1, 0, 0.1), (2, 0, 9.0), (3, 2, 0.1)) v (mmsi, north, sog)
                """).update();

        assertThat(ports.waitingVessels("INNSA")).extracting(WaitingVessel::mmsi).containsExactly(1);
        assertThat(ports.waitingVessels("AEJEA")).isEmpty();
    }

    @Test
    void indexIsTheSeverityOfTheCurrentSignal() {
        assertThat(ports.ports()).hasSize(13).allSatisfy(port -> assertThat(port.congestionIdx()).isNull());
        assertThat(ports.chokepoints()).hasSize(6);

        signal("old", "CONGESTION", 0.9, "INNSA", null, "3 days", "2 days");
        signal("now", "CONGESTION", 0.4, "INNSA", null, "1 hour", null);
        signal("storm", "WEATHER", 0.8, "INNSA", null, "1 minute", null);
        signal("strait", "CHOKEPOINT", 0.7, null, "bab_el_mandeb", "1 hour", null);

        assertThat(ports.port("INNSA")).get().satisfies(port -> {
            assertThat(port.congestionIdx()).isEqualTo(0.4);
            assertThat(port.dataOrigin()).isEqualTo(DataOrigin.SYNTHETIC);
        });
        assertThat(ports.chokepoints()).filteredOn(c -> c.riskIdx() != null)
                .singleElement().satisfies(c -> assertThat(c.id()).isEqualTo("bab_el_mandeb"));

        assertThat(signals.list(null, null, false, 10, 0).items()).extracting(Signal::title)
                .containsExactly("storm", "strait", "now", "old");
        assertThat(signals.list(SignalType.CONGESTION, Instant.now().minus(Duration.ofHours(2)), false, 10, 0).total())
                .isEqualTo(1);
        assertThat(signals.list(null, null, true, 10, 0).items()).extracting(Signal::title)
                .containsExactly("storm", "strait", "now");
    }

    @Test
    void congestionCoversTheRequestedDays() {
        jdbc.sql("""
                INSERT INTO port_congestion_daily (port_locode, day, vessels_waiting, source, data_origin)
                SELECT 'INNSA', current_date - d, d, 'test', 'SYNTHETIC' FROM generate_series(0, 5) d
                """).update();

        assertThat(ports.congestion("INNSA", 3)).extracting(CongestionDay::vesselsWaiting).containsExactly(2, 1, 0);
    }

    private void signal(String title, String type, double severity, String locode, String chokepoint, String from,
            String to) {
        jdbc.sql("""
                INSERT INTO signal_event (type, source, external_id, severity, title, related_locode,
                                          related_chokepoint, valid_from, valid_to, data_origin)
                VALUES (?, 'test', ?, ?, ?, ?, ?, now() - ?::interval, now() - ?::interval, 'SYNTHETIC')
                """).params(type, title, severity, title, locode, chokepoint, from, to).update();
    }
}
