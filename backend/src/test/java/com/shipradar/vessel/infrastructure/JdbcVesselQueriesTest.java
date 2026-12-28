package com.shipradar.vessel.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.DatabaseTest;
import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.vessel.api.MapVessel;
import com.shipradar.vessel.api.Position;
import com.shipradar.vessel.api.VesselDetail;
import com.shipradar.vessel.api.VesselSummary;
import com.shipradar.vessel.application.VesselFilter;
import com.shipradar.vessel.application.VesselQueries;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/** Three vessels: 1 is scored HIGH, 2 has no score today, 3 was last seen two days ago. */
@DatabaseTest
@Transactional
class JdbcVesselQueriesTest {

    private static final VesselFilter ALL = new VesselFilter(null, null, null, null);

    @Autowired
    private VesselQueries queries;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void insertVessels() {
        jdbc.sql("DELETE FROM risk_score").update();
        jdbc.sql("DELETE FROM vessel_position").update();
        jdbc.sql("""
                INSERT INTO vessel (mmsi, name, data_origin)
                VALUES (1, 'ONE', 'REPLAY'), (2, 'TWO', 'LIVE_DIGITRAFFIC'), (3, 'THREE', 'REPLAY')
                """).update();
        position(1, "3 hours", 10, 170);
        position(1, "10 minutes", 11, 179);
        position(2, "5 minutes", 60, 25);
        position(3, "2 days", 0, 0);
        score(1, "2 hours", 20, "LOW");
        score(1, "1 minute", 80, "HIGH");
        score(2, "25 hours", 99, "HIGH");
    }

    @Test
    void listHasTheLatestPositionAndScoreWithTheHighestRiskFirst() {
        var page = queries.list(ALL, 10, 0);

        assertThat(page.total()).isEqualTo(2);
        assertThat(page.items()).extracting(VesselSummary::mmsi).containsExactly(1, 2);
        VesselSummary first = page.items().getFirst();
        assertThat(first.position().lat()).isEqualTo(11);
        assertThat(first.risk().riskScore()).isEqualTo(80);
        assertThat(first.risk().components()).containsEntry("congestion", 0.5);
        assertThat(first.risk().anomalyReasons()).containsExactly("slow");
        assertThat(page.items().getLast().risk()).as("older than 24 hours").isNull();
    }

    @Test
    void theMapGetsAllVesselsOfItsArea() {
        assertThat(queries.map(null)).extracting(MapVessel::mmsi).containsExactly(1, 2);
        assertThat(queries.map(List.of(170.0, 0.0, 180.0, 20.0))).singleElement().satisfies(vessel -> {
            assertThat(vessel.name()).isEqualTo("ONE");
            assertThat(vessel.riskLevel()).isEqualTo(RiskLevel.HIGH);
            assertThat(vessel.dataOrigin()).isEqualTo(DataOrigin.REPLAY);
        });
    }

    @Test
    void textFindsNamesAndTheStartOfTheMmsi() {
        assertThat(mmsis(new VesselFilter(null, "wo", null, null))).containsExactly(2);
        assertThat(mmsis(new VesselFilter(null, "1", null, null))).containsExactly(1);
        assertThat(mmsis(new VesselFilter(null, "%", null, null))).as("no wildcard").isEmpty();
    }

    @Test
    void aSimulatedVesselThatStoppedSendingLeavesTheMap() {
        jdbc.sql("UPDATE vessel_position SET data_origin = 'SIMULATED' WHERE mmsi = 1").update();
        // 5 minutes are 50 on the simulated clock
        position(1, "5 minutes", 11, 178);
        jdbc.sql("UPDATE vessel_position SET data_origin = 'SIMULATED' WHERE mmsi = 1").update();
        assertThat(mmsis(ALL)).contains(1);

        jdbc.sql("DELETE FROM vessel_position WHERE mmsi = 1 AND ts > now() - interval '6 minutes'").update();
        assertThat(mmsis(ALL)).as("silent for 100 minutes on its clock").doesNotContain(1);
    }

    @Test
    void namesWhoHeardAShipFromOpenWaters() {
        jdbc.sql("UPDATE vessel SET data_origin = 'LIVE_OTHER', position_source = 'aishub' WHERE mmsi = 2").update();
        jdbc.sql("UPDATE vessel_position SET data_origin = 'LIVE_OTHER', position_source = 'aishub' WHERE mmsi = 2").update();

        assertThat(queries.detail(2).orElseThrow().summary().position().source()).isEqualTo("aishub");
        assertThat(queries.track(2, 1)).extracting(Position::source).containsExactly("aishub");
        assertThat(queries.list(ALL, 10, 0).items()).extracting(v -> v.position().source()).containsExactly(null, "aishub");
    }

    @Test
    void listFiltersAndPages() {
        assertThat(mmsis(new VesselFilter(List.of(20.0, 50.0, 30.0, 70.0), null, null, null))).containsExactly(2);
        assertThat(mmsis(new VesselFilter(List.of(175.0, 0.0, -175.0, 20.0), null, null, null)))
                .as("across the 180 degree meridian").containsExactly(1);
        assertThat(mmsis(new VesselFilter(null, null, DataOrigin.LIVE_DIGITRAFFIC, null))).containsExactly(2);
        assertThat(mmsis(new VesselFilter(null, null, null, RiskLevel.HIGH))).containsExactly(1);

        var second = queries.list(ALL, 1, 1);
        assertThat(second.items()).extracting(VesselSummary::mmsi).containsExactly(2);
        assertThat(second.total()).isEqualTo(2);
        assertThat(queries.list(ALL, 1, 9).total()).isEqualTo(2);
    }

    @Test
    void topRiskHasOnlyScoredVesselsAndFiltersByCurrentVoyage() {
        assertThat(queries.topRisk(10, null)).extracting(VesselSummary::mmsi).containsExactly(1);
        assertThat(queries.topRisk(10, "INNSA")).isEmpty();

        jdbc.sql("""
                INSERT INTO voyage (mmsi, dest_locode, status, data_origin) VALUES (1, 'INNSA', 'UNDERWAY', 'REPLAY')
                """).update();
        assertThat(queries.topRisk(10, "INNSA")).extracting(VesselSummary::mmsi).containsExactly(1);
        jdbc.sql("UPDATE risk_score SET eta_hours = 10.5 WHERE mmsi = 1").update();
        VesselDetail detail = queries.detail(1).orElseThrow();
        assertThat(detail.destLocode()).isEqualTo("INNSA");
        assertThat(detail.predictedEta()).isEqualTo(detail.summary().risk().ts().plus(Duration.ofMinutes(630)));
    }

    @Test
    void theArrivalOfASimulatedVesselIsOnItsOwnClock() {
        jdbc.sql("UPDATE risk_score SET eta_hours = 10.5, remaining_nm = 150 WHERE mmsi = 1").update();
        jdbc.sql("INSERT INTO voyage (mmsi, dest_locode, status, data_origin) VALUES (1, 'INNSA', 'UNDERWAY', 'SIMULATED')").update();
        assertThat(queries.detail(1).orElseThrow().simulatedClock()).as("a replay of real ships").isNull();

        jdbc.sql("UPDATE vessel SET data_origin = 'SIMULATED' WHERE mmsi = 1").update();
        VesselDetail detail = queries.detail(1).orElseThrow();

        assertThat(detail.remainingNm()).isEqualTo(150);
        assertThat(detail.simulatedClock().speedup()).isEqualTo(10);
        // Scored one minute ago, which is 10 minutes on the simulated clock
        assertThat(Duration.between(detail.simulatedClock().time(), detail.predictedEta()))
                .isCloseTo(Duration.ofMinutes(630 - 10), Duration.ofMinutes(3));
    }

    @Test
    void detailWorksForAVesselThatIsOutOfRange() {
        assertThat(queries.detail(3)).get().satisfies(vessel -> {
            assertThat(vessel.summary().name()).isEqualTo("THREE");
            assertThat(vessel.summary().position()).isNull();
        });
        assertThat(queries.detail(4)).isEmpty();
        assertThat(queries.exists(4)).isFalse();
    }

    @Test
    void trackKeepsTheLastPositionOfEveryMinute() {
        jdbc.sql("""
                INSERT INTO vessel_position (mmsi, ts, lat, lon, data_origin)
                SELECT 2, date_trunc('minute', now()) - interval '1 hour' + s * interval '10 seconds', s, 0, 'REPLAY'
                FROM generate_series(0, 11) s
                """).update();

        assertThat(queries.track(2, 6)).extracting(Position::lat).containsExactly(5.0, 11.0, 60.0);
        assertThat(queries.track(1, 1)).hasSize(1);
    }

    @Test
    void scoresAreOldestFirstWithinThePeriod() {
        assertThat(queries.scores(1, 24)).extracting(s -> s.riskScore()).containsExactly(20.0, 80.0);
        assertThat(queries.scores(1, 1)).hasSize(1);
    }

    private List<Integer> mmsis(VesselFilter filter) {
        return queries.list(filter, 10, 0).items().stream().map(VesselSummary::mmsi).toList();
    }

    private void position(int mmsi, String age, double lat, double lon) {
        jdbc.sql("""
                INSERT INTO vessel_position (mmsi, ts, lat, lon, data_origin)
                VALUES (?, now() - ?::interval, ?, ?, 'REPLAY')
                """).params(mmsi, age, lat, lon).update();
    }

    private void score(int mmsi, String age, double score, String level) {
        jdbc.sql("""
                INSERT INTO risk_score (mmsi, scored_at, risk_score, risk_level, components, top_reason, anomaly_flag,
                                        anomaly_reasons, scorer, model_version, data_origin)
                VALUES (?, now() - ?::interval, ?, ?, '{"congestion": 0.5}', 'test', false, '["slow"]', 'RULE', 'v1',
                        'REPLAY')
                """).params(mmsi, age, score, level).update();
    }
}
