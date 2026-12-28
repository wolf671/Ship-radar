package com.shipradar.risk.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.shipradar.DatabaseTest;
import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.application.FeatureBuilder.Candidate;
import com.shipradar.risk.application.RiskStore.OriginatedScore;
import com.shipradar.risk.domain.JavaRuleScorer;
import com.shipradar.risk.domain.RiskWeights;
import com.shipradar.risk.domain.VesselFeatures;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

@DatabaseTest
@Transactional
class JdbcFeatureBuilderTest {

    private static final int MMSI = 111000222;
    /** Half a minute past a full one, so that positions with whole minutes between them never share a minute. */
    private static final Instant NOW = Instant.now().minusSeconds(60).truncatedTo(ChronoUnit.MINUTES).plusSeconds(30);

    @Autowired
    private JdbcFeatureBuilder builder;

    @Autowired
    private JdbcRiskStore store;

    @Autowired
    private JdbcClient jdbc;

    private void vessel(DataOrigin origin, String destination) {
        jdbc.sql("INSERT INTO vessel (mmsi, draught_m, reported_eta, data_origin) VALUES (?, 10, ?, ?)")
                .params(MMSI, NOW.plus(Duration.ofHours(12)).atOffset(ZoneOffset.UTC), origin.name()).update();
        if (destination != null) {
            jdbc.sql("INSERT INTO voyage (mmsi, dest_locode, started_at, status, data_origin)"
                    + " VALUES (?, ?, now(), 'UNDERWAY', ?)").params(MMSI, destination, origin.name()).update();
        }
    }

    private void position(DataOrigin origin, long minutesAgo, double lat, double lon, Double sog, Double cog, int status) {
        jdbc.sql("INSERT INTO vessel_position (mmsi, ts, lat, lon, sog, cog, nav_status, data_origin)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)").params(Arrays.asList(MMSI,
                        NOW.minus(Duration.ofMinutes(minutesAgo)).atOffset(ZoneOffset.UTC), lat, lon, sog, cog, status,
                        origin.name())).update();
    }

    private void signal(String type, String source, String id, double severity, double lat, double lon, String locode,
            String chokepoint, String payload, String origin) {
        jdbc.sql("""
                INSERT INTO signal_event (type, source, external_id, severity, title, lat, lon, related_locode,
                                          related_chokepoint, valid_from, valid_to, payload, data_origin)
                VALUES (?, ?, ?, ?, 't', ?, ?, ?, ?, now() - interval '1 minute', now() + interval '1 hour', ?::jsonb, ?)
                """).params(Arrays.asList(type, source, id, severity, lat, lon, locode, chokepoint, payload, origin))
                .update();
    }

    private long found() {
        return builder.candidates().stream().filter(c -> c.features().mmsi() == MMSI).count();
    }

    private Candidate only() {
        return builder.candidates().stream().filter(c -> c.features().mmsi() == MMSI).findFirst().orElseThrow();
    }

    @Test
    void aVesselWithoutHistoryAndSignalsHasUnknownsAndNoZeros() {
        vessel(DataOrigin.LIVE_DIGITRAFFIC, null);
        position(DataOrigin.LIVE_DIGITRAFFIC, 0, 60, 20, null, null, 0);

        Candidate candidate = only();

        assertThat(candidate.origin()).isEqualTo(DataOrigin.LIVE_DIGITRAFFIC);
        VesselFeatures f = candidate.features();
        assertThat(f.reportedEtaHours()).isEqualTo(12, within(0.01));
        assertThat(f.draughtM()).isEqualTo(10);
        assertThat(Arrays.asList(f.sog(), f.remainingNm(), f.sogMean6h(), f.sogStd6h(), f.sogDropRatio(), f.congestionIdx(),
                f.waveHeightM(), f.chokepointIdx(), f.newsIdx(), f.disasterIdx(), f.gapMinutes(), f.impliedSpeedKn(),
                f.radiusNm3h(), f.draughtChangeM(), f.step())).containsOnlyNulls();
    }

    @Test
    void vesselsWithoutARecentPositionAreLeftOut() {
        vessel(DataOrigin.REPLAY, null);
        position(DataOrigin.REPLAY, 11, 60, 20, 5.0, 0.0, 0);

        assertThat(builder.candidates()).noneMatch(c -> c.features().mmsi() == MMSI);
    }

    @Test
    void theRouteFollowsTheSeaAndShowsWhatLiesAhead() {
        vessel(DataOrigin.REPLAY, "LKCMB");
        // In the Red Sea, bound for Colombo
        position(DataOrigin.REPLAY, 0, 24, 36.7, 12.0, 160.0, 0);
        signal("CHOKEPOINT", "s", "1", 0.7, 12.7886, 43.34954, null, "bab_el_mandeb", null, "LIVE_OTHER");
        signal("CHOKEPOINT", "s", "2", 0.9, 26.29685, 56.85984, null, "hormuz", null, "LIVE_OTHER");
        signal("NEWS", "s", "3", 0.3, 6.95, 79.84, "LKCMB", null, null, "LIVE_OTHER");
        signal("DISASTER", "gdacs", "TC:1:1", 0.6, 13, 50, null, null, null, "LIVE_OTHER");
        signal("DISASTER", "gdacs", "WF:1:1", 1, 13, 50, null, null, null, "LIVE_OTHER");
        signal("WEATHER", "s", "4", 0.5, 13, 50, null, null, "{\"waveHeightM\": 4, \"windMs\": 9}", "LIVE_OTHER");
        signal("WEATHER", "s", "5", 0, 23, 37, null, null, "{\"waveHeightM\": 1.5, \"windMs\": 14}", "LIVE_OTHER");

        VesselFeatures f = only().features();

        // About 3,400 nm from Suez. The straight line over Arabia is about 2,700 from here
        assertThat(f.remainingNm()).isBetween(2900.0, 3200.0);
        assertThat(f.chokepointIdx()).isEqualTo(0.7);
        assertThat(f.chokepointName()).isEqualTo("Bab el-Mandeb");
        assertThat(f.newsIdx()).isEqualTo(0.3);
        assertThat(f.disasterIdx()).as("no forest fire").isEqualTo(0.6);
        assertThat(f.waveHeightM()).as("only the weather around the vessel").isEqualTo(1.5);
        assertThat(f.windSpeedMs()).isEqualTo(14);
        assertThat(only().origin()).as("the position is less real than the signals").isEqualTo(DataOrigin.REPLAY);
    }

    @Test
    void whatIsBehindTheVesselDoesNotCount() {
        vessel(DataOrigin.REPLAY, "LKCMB");
        position(DataOrigin.REPLAY, 0, 9, 65, 12.0, 100.0, 0);
        signal("CHOKEPOINT", "s", "1", 0.7, 12.7886, 43.34954, null, "bab_el_mandeb", null, "LIVE_OTHER");

        assertThat(only().features().chokepointIdx()).isNull();
    }

    @Test
    void simulatedSignalsCountOnlyForSimulatedVessels() {
        vessel(DataOrigin.LIVE_DIGITRAFFIC, null);
        position(DataOrigin.LIVE_DIGITRAFFIC, 0, 12.7, 43.3, 0.1, null, 1);
        signal("DISASTER", "s", "1", 1, 12.7, 43.3, null, null, null, "SIMULATED");
        signal("DISASTER", "s", "2", 0.2, 12.7, 43.3, null, null, null, "LIVE_OTHER");

        assertThat(only().features().disasterIdx()).isEqualTo(0.2);
        assertThat(only().origin()).as("a live signal changes nothing").isEqualTo(DataOrigin.LIVE_DIGITRAFFIC);

        jdbc.sql("UPDATE vessel_position SET data_origin = 'SIMULATED' WHERE mmsi = " + MMSI).update();
        assertThat(only().features().disasterIdx()).isEqualTo(1);
        assertThat(only().origin()).isEqualTo(DataOrigin.SIMULATED);
    }

    @Test
    void shipsFromOpenWatersAreScoredEveryFiveMinutes() {
        jdbc.sql("INSERT INTO vessel (mmsi, data_origin, position_source) VALUES (?, 'LIVE_OTHER', 'aishub')").param(MMSI).update();
        jdbc.sql("""
                INSERT INTO vessel_position (mmsi, ts, lat, lon, data_origin, position_source)
                VALUES (?, now(), 18, 72, 'LIVE_OTHER', 'aishub')
                """).param(MMSI).update();
        Candidate candidate = only();
        assertThat(candidate.origin()).isEqualTo(DataOrigin.LIVE_OTHER);

        store.save(List.of(new OriginatedScore(JavaRuleScorer.score(candidate.features(), RiskWeights.DEFAULT),
                candidate.origin(), null)), Instant.now());
        assertThat(jdbc.sql("SELECT position_source FROM risk_score WHERE mmsi = ?").param(MMSI).query(String.class).single())
                .isEqualTo("aishub");
        assertThat(found()).isZero();

        jdbc.sql("UPDATE risk_score SET scored_at = now() - interval '5 minutes' WHERE mmsi = ?").param(MMSI).update();
        assertThat(found()).isEqualTo(1);
        jdbc.sql("UPDATE risk_score SET scored_at = now() - interval '73 hours' WHERE mmsi = ?").param(MMSI).update();
        assertThat(store.deleteOlderThan(Duration.ofDays(7))).isPositive();
    }

    @Test
    void congestionIsThatOfTheDestinationOrOfThePortWhereTheVesselLies() {
        vessel(DataOrigin.SIMULATED, null);
        position(DataOrigin.SIMULATED, 0, 18.85, 72.75, 0.1, null, 1);
        signal("CONGESTION", "ais", "1", 1, 18.9, 72.9, "INNSA", null, "{\"waiting\": 9, \"usual\": 3}", "SIMULATED");
        signal("CONGESTION", "ais", "2", 0.3, 6.9, 79.8, "LKCMB", null, "{\"waiting\": 1}", "SIMULATED");

        VesselFeatures waiting = only().features();
        assertThat(waiting.congestionLocode()).isEqualTo("INNSA");
        assertThat(waiting.congestionIdx()).isEqualTo(1);
        assertThat(waiting.vesselsWaiting()).isEqualTo(9);
        assertThat(waiting.vesselsUsual()).isEqualTo(3);

        jdbc.sql("INSERT INTO voyage (mmsi, dest_locode, started_at, status, data_origin)"
                + " VALUES (" + MMSI + ", 'LKCMB', now(), 'UNDERWAY', 'SIMULATED')").update();
        VesselFeatures leaving = only().features();
        assertThat(leaving.congestionLocode()).isEqualTo("LKCMB");
        assertThat(leaving.vesselsUsual()).isNull();
    }

    @Test
    void movementIsMeasuredPerMinute() {
        vessel(DataOrigin.REPLAY, null);
        // 4 hours at 12 knots to the north, then 40 minutes of silence, then slow with another course
        for (int minute = 280; minute >= 41; minute--) {
            position(DataOrigin.REPLAY, minute, 50 + (280 - minute) * 0.2 / 60, 20, 12.0, 355.0, 0);
        }
        position(DataOrigin.REPLAY, 1, 50.93, 20, 4.0, 5.0, 0);
        position(DataOrigin.REPLAY, 0, 50.93, 20, 3.0, 25.0, 0);

        VesselFeatures f = only().features();

        assertThat(f.gapMinutes()).isEqualTo(40, within(0.01));
        assertThat(f.impliedSpeedKn()).isEqualTo(12, within(0.2));
        assertThat(f.radiusNm3h()).isEqualTo(35.6, within(0.5));
        assertThat(f.sogMean6h()).isBetween(11.5, 12.0);
        // 48 or 49 means of 12 knots and one of 3.5
        assertThat(f.sogStd6h()).isBetween(1.0, 1.7);
        assertThat(f.sogDropRatio()).isEqualTo(1 - 3 / f.sogMean6h(), within(1e-9));
        assertThat(f.step().gapMinutes()).isEqualTo(1, within(0.01));
        assertThat(f.step().speedDeltaKn()).isEqualTo(1);
        assertThat(f.step().courseDeltaDeg()).isEqualTo(20);
        assertThat(f.step().distanceJumpNm()).isZero();
    }

    @Test
    void courseChangesCrossNorthAndJumpsAreFound() {
        vessel(DataOrigin.REPLAY, null);
        position(DataOrigin.REPLAY, 10, 50, 20, 10.0, 350.0, 0);
        position(DataOrigin.REPLAY, 0, 51, 20, 12.0, 20.0, 0);

        VesselFeatures f = only().features();

        assertThat(f.step().courseDeltaDeg()).isEqualTo(30);
        assertThat(f.step().distanceJumpNm()).isEqualTo(58, within(0.5));
        assertThat(f.impliedSpeedKn()).isEqualTo(360, within(2.0));
        assertThat(f.radiusNm3h()).as("not enough history").isNull();
    }

    @Test
    void simulatedVesselsAreMeasuredWithTheirOwnClock() {
        vessel(DataOrigin.SIMULATED, "INNSA");
        // 12 hours ahead on the simulated clock
        jdbc.sql("UPDATE vessel SET reported_eta = fn_vessel_time('SIMULATED', ?) + interval '12 hours' WHERE mmsi = ?")
                .params(NOW.atOffset(ZoneOffset.UTC), MMSI).update();
        // The default speedup is 10, so 2 minutes are 20 simulated ones: 5 nm at 15 knots
        position(DataOrigin.SIMULATED, 2, 17.5, 62, 15.0, 0.0, 0);
        position(DataOrigin.SIMULATED, 0, 17.5 + 5.0 / 60, 62, 15.0, 0.0, 0);

        VesselFeatures f = only().features();

        assertThat(f.impliedSpeedKn()).isEqualTo(15, within(0.2));
        assertThat(f.step().distanceJumpNm()).isZero();
        assertThat(f.gapMinutes()).isEqualTo(20, within(0.01));
        assertThat(f.reportedEtaHours()).isEqualTo(12, within(0.01));
        assertThat(f.remainingNm()).as("never divided by the speedup").isBetween(620.0, 720.0);
    }

    @Test
    void anEtaThatTheCrewNeverUpdatedCountsAsUnknown() {
        assertThat(JdbcFeatureBuilder.currentEta(-24.0, 10.0)).isEqualTo(-24);
        assertThat(JdbcFeatureBuilder.currentEta(-24.1, 10.0)).isNull();
        // 80 nm take 10 hours at 8 knots, and a week of waiting may come on top
        assertThat(JdbcFeatureBuilder.currentEta(178.0, 80.0)).isEqualTo(178);
        assertThat(JdbcFeatureBuilder.currentEta(178.1, 80.0)).isNull();
        assertThat(JdbcFeatureBuilder.currentEta(900.0, null)).as("no distance to compare with").isEqualTo(900);
        assertThat(JdbcFeatureBuilder.currentEta(null, 80.0)).isNull();
    }

    @Test
    void anOldEtaDoesNotReachTheScorers() {
        vessel(DataOrigin.REPLAY, "INNSA");
        jdbc.sql("UPDATE vessel SET reported_eta = ? WHERE mmsi = ?")
                .params(NOW.plus(Duration.ofDays(50)).atOffset(ZoneOffset.UTC), MMSI).update();
        position(DataOrigin.REPLAY, 0, 17.5, 62, 15.0, 0.0, 0);

        assertThat(only().features().remainingNm()).isNotNull();
        assertThat(only().features().reportedEtaHours()).isNull();
    }

    @Test
    void theDistanceIsUnknownFarFromAllLanes() {
        vessel(DataOrigin.LIVE_DIGITRAFFIC, "LKCMB");
        position(DataOrigin.LIVE_DIGITRAFFIC, 0, -45, 160, 12.0, 0.0, 0);

        assertThat(only().features().destLocode()).isEqualTo("LKCMB");
        assertThat(only().features().remainingNm()).isNull();
        assertThat(only().remainingNm()).isNull();
    }

    @Test
    void aShipThatWaitsOffItsPortStillHasADistance() {
        vessel(DataOrigin.SIMULATED, null);
        position(DataOrigin.SIMULATED, 0, 18.85, 72.75, 0.1, null, 1);
        assertThat(only().remainingNm()).as("the destination is not known").isNull();

        jdbc.sql("UPDATE vessel SET destination_raw = 'JNPT' WHERE mmsi = " + MMSI).update();
        assertThat(only().remainingNm()).as("the straight line is 11.5").isBetween(11.5, 18.0);
        assertThat(only().features().remainingNm()).as("no voyage, so no prediction").isNull();

        jdbc.sql("UPDATE vessel SET destination_raw = 'COLOMBO' WHERE mmsi = " + MMSI).update();
        assertThat(only().remainingNm()).as("lies here, but is bound for another port").isNull();
    }

    @Test
    void draughtChangesComeFromTheAuditLog() {
        vessel(DataOrigin.REPLAY, null);
        position(DataOrigin.REPLAY, 0, 50, 20, 10.0, 350.0, 0);
        jdbc.sql("UPDATE vessel SET draught_m = 7.5 WHERE mmsi = " + MMSI).update();
        jdbc.sql("UPDATE vessel SET name = 'X' WHERE mmsi = " + MMSI).update();

        assertThat(only().features().draughtChangeM()).isEqualTo(2.5);
    }
}
