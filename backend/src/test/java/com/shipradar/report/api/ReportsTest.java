package com.shipradar.report.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.jayway.jsonpath.JsonPath;
import com.shipradar.DatabaseTest;
import com.shipradar.ask.domain.SqlGuard;
import com.shipradar.report.application.ReportQueries;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The reporting views with real rows, through the API and as the BI user. */
@DatabaseTest
@TestPropertySource(properties = "shipradar.admin.bi-reader-password=it's a test")
class ReportsTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private ReportQueries reports;

    @Autowired
    private PostgreSQLContainer postgres;

    /** Three ships to Mundra (one live and late, one simulated and early, one without a name) and one to nowhere. */
    @BeforeEach
    void ships() {
        // In the Strait of Hormuz, on the way from Jebel Ali to Mundra
        ship(1, "=LATE, \"ONE\"", "LIVE_DIGITRAFFIC", 26.3, 56.8, 80, "HIGH", 5.0, "'SYNTHETIC'");
        ship(2, "EARLY", "SIMULATED", 26.3, 56.8, 50, "MEDIUM", -3.0, "NULL");
        ship(3, null, "LIVE_DIGITRAFFIC", 22.5, 69.0, 11, "LOW", 1.0, "'SYNTHETIC'");
        ship(4, "NOWHERE", "LIVE_DIGITRAFFIC", 60.0, 25.0, 5, "LOW", null, "NULL");
        for (int mmsi = 1; mmsi <= 3; mmsi++) {
            voyage(mmsi, null, "INMUN", "UNDERWAY", mmsi == 2 ? "SIMULATED" : "LIVE_DIGITRAFFIC", "NULL");
        }
        // Arrived 2 hours late yesterday, and one 40 days ago that no longer counts
        voyage(3, "AEJEA", "INMUN", "ARRIVED", "LIVE_DIGITRAFFIC", "now() - interval '1 day'");
        voyage(3, "AEJEA", "INMUN", "ARRIVED", "LIVE_DIGITRAFFIC", "now() - interval '40 days'");
        jdbc.sql("""
                INSERT INTO port_congestion_daily (port_locode, day, vessels_waiting, portwatch_calls, source, data_origin)
                VALUES ('INMUN', current_date, 4, NULL, 'ais', 'SIMULATED'), ('INMUN', current_date - 5, NULL, 9, 'portwatch', 'LIVE_OTHER'),
                       ('INNSA', current_date - 5, 7, NULL, 'ais', 'SIMULATED')
                """).update();
    }

    @AfterEach
    void clean() {
        for (String table : List.of("risk_score", "voyage", "vessel_position", "vessel")) {
            jdbc.sql("DELETE FROM " + table + " WHERE mmsi < 10").update();
        }
        jdbc.sql("DELETE FROM port_congestion_daily").update();
        jdbc.sql("DELETE FROM risk_daily").update();
        jdbc.sql("DELETE FROM port_call WHERE source = 't'").update();
    }

    private void ship(int mmsi, String name, String origin, double lat, double lon, int score, String level, Double delay,
            String model) {
        jdbc.sql("INSERT INTO vessel (mmsi, name, ship_type, data_origin) VALUES (?, ?, 70, ?)").params(mmsi, name, origin)
                .update();
        jdbc.sql("INSERT INTO vessel_position (mmsi, ts, lat, lon, data_origin) VALUES (?, now(), ?, ?, ?)")
                .params(mmsi, lat, lon, origin).update();
        jdbc.sql("""
                INSERT INTO risk_score (mmsi, scored_at, risk_score, risk_level, components, top_reason, anomaly_flag, anomaly_reasons,
                                        model_version, scorer, data_origin, eta_hours, delay_hours, eta_model_origin)
                VALUES (?, now(), ?, ?, '{"weather": 5}', 'Storm', false, '[]', 'v', 'ML', ?, 10, ?, %s)
                """.formatted(model)).params(mmsi, score, level, origin, delay).update();
    }

    private void voyage(int mmsi, String from, String to, String status, String origin, String arrival) {
        jdbc.sql("""
                INSERT INTO voyage (mmsi, origin_locode, dest_locode, started_at, reported_eta, actual_arrival, status, data_origin)
                VALUES (?, ?, ?, now() - interval '50 days', coalesce((%1$s)::timestamptz - interval '2 hours', now() + interval '5 hours'), %1$s, ?, ?)
                """.formatted(arrival)).params(mmsi, from, to, status, origin).update();
    }

    private MockHttpServletResponse response(String path) throws Exception {
        return mvc.perform(get("/api/v1/reports/" + path)).andReturn().getResponse();
    }

    private Object read(String path, String json) throws Exception {
        MockHttpServletResponse response = response(path);
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(200);
        return JsonPath.read(response.getContentAsString(), json);
    }

    @Test
    void summaryCountsAllShips() throws Exception {
        assertThat(read("summary", "$")).hasToString("{shipsTracked=4, shipsHigh=1, shipsWithoutPort=1, shipsWithDelay=3, avgDelayHours=1.0,"
                + " originMix={LIVE_DIGITRAFFIC=3, SIMULATED=1}, etaModelOrigin=SYNTHETIC}");
    }

    @Test
    void portsAtRiskNamesEveryOriginAndIgnoresOldCounts() throws Exception {
        assertThat(read("ports-at-risk", "$.length()")).isEqualTo(13);
        assertThat(read("ports-at-risk", "$[0]")).hasToString("{locode=INMUN, name=Mundra, country=IN, shipsTotal=3, shipsHigh=1,"
                + " shipsMedium=1, avgDelayHours=1.0, waitingNow=4, originMix={LIVE_DIGITRAFFIC=2, SIMULATED=1},"
                + " dataOrigin=SIMULATED, etaModelOrigin=SYNTHETIC}");
        assertThat(read("ports-at-risk", "$[?(@.locode == 'INNSA')].waitingNow")).hasToString("[null]");
    }

    @Test
    void lateShipsAreThoseWithADelayTheLongestFirst() throws Exception {
        assertThat(read("late-ships?locode=INMUN", "$[*].name")).isEqualTo(List.of("=LATE, \"ONE\"", "MMSI 3"));
        assertThat(read("late-ships?locode=INMUN", "$[0].predictedEta")).isNotNull();
        assertThat(read("late-ships?locode=INNSA", "$")).isEqualTo(List.of());
    }

    @Test
    void delayCountsAVoyageInItsRouteAndInTheChokepointAhead() throws Exception {
        assertThat(read("delay-by-route", "$[*]['kind','name','n','avgDelayHours','p90DelayHours']")).hasToString(
                "[{\"kind\":\"ROUTE\",\"name\":\"Jebel Ali to Mundra\",\"n\":1,\"avgDelayHours\":2.0,\"p90DelayHours\":2.0},"
                        + "{\"kind\":\"ROUTE\",\"name\":\"Unknown port to Mundra\",\"n\":3,\"avgDelayHours\":1.0,\"p90DelayHours\":4.2},"
                        // Ships 1 and 2 and the arrived voyage. Ship 3 has passed it
                        + "{\"kind\":\"CHOKEPOINT\",\"name\":\"Strait of Hormuz\",\"n\":3,\"avgDelayHours\":1.3,\"p90DelayHours\":4.4}]");
        assertThat(read("delay-by-route", "$[2].originMix")).hasToString("{LIVE_DIGITRAFFIC=2, SIMULATED=1}");
    }

    @Test
    void scoreHistoryAddsSamplesAndStaysWithoutTheScores() throws Exception {
        reports.recordScores();
        jdbc.sql("UPDATE risk_score SET risk_score = 20, risk_level = 'LOW' WHERE mmsi = 1").update();
        reports.recordScores();
        jdbc.sql("DELETE FROM risk_score").update();

        // (80 + 50 + 11 + 20 + 50 + 11) / 6
        assertThat(read("score-history?locode=INMUN", "$[*]['locode','avgRisk','highCount','dataOrigin']")).hasToString(
                "[{\"locode\":\"INMUN\",\"avgRisk\":37.0,\"highCount\":1,\"dataOrigin\":\"SIMULATED\"}]");
        assertThat(read("score-history", "$.length()")).isEqualTo(1);
        assertThat(read("score-history?locode=INNSA", "$")).isEqualTo(List.of());
    }

    /** A score of a ship that left 50 days ago, some hours ago, with the arrivals that it expected in hours from then. */
    private void prediction(int mmsi, double hoursAgo, double eta, double delay, String model) {
        jdbc.sql("""
                INSERT INTO risk_score (mmsi, scored_at, risk_score, risk_level, components, top_reason, anomaly_flag, anomaly_reasons,
                                        model_version, scorer, data_origin, eta_hours, delay_hours, eta_model_origin)
                SELECT mmsi, now() - ? * interval '1 hour', 5, 'LOW', '{}', 't', false, '[]', 'v', 'ML', data_origin, ?, ?, ?
                FROM vessel WHERE mmsi = ?
                """).params(hoursAgo, eta, delay, model, mmsi).update();
    }

    private void portCall(Integer mmsi, Integer imo, String port, double hoursAgo) {
        jdbc.sql("""
                INSERT INTO port_call (source, source_id, mmsi, imo, port_locode, ata, data_origin)
                VALUES ('t', gen_random_uuid()::text, ?, ?, ?, now() - ? * interval '1 hour', 'LIVE_DIGITRAFFIC')
                """).param(mmsi).param(imo).param(port).param(hoursAgo).update();
    }

    @Test
    void etaAccuracyComparesTheModelWithTheCrewAtTheSameMoment() throws Exception {
        jdbc.sql("UPDATE voyage SET started_at = now() - interval '49 days' WHERE status = 'UNDERWAY'").update();
        // Ship 1 berthed 10 hours ago, by its port. The model was 2 hours late, the crew 1 hour early
        portCall(1, null, "INMUN", 10);
        prediction(1, 16.5, 8.5, 3, "SYNTHETIC");
        // Too long before the arrival, and a prediction without the model
        prediction(1, 18, 90, 0, "SYNTHETIC");
        prediction(1, 13.1, 90, 0, null);
        // Ship 3 is only known by its IMO number. The model was exact, the crew 4 hours early
        jdbc.sql("UPDATE vessel SET imo = 9 WHERE mmsi = 3").update();
        portCall(null, 9, "INMUN", 10);
        prediction(3, 16.2, 6.2, 4, "SYNTHETIC");
        // Another port, and a second visit that the prediction was not for
        portCall(3, null, "INNSA", 10);
        portCall(1, null, "INMUN", 1);
        assertThat(read("eta-accuracy", "$[*]['hoursBefore','arrivals','modelErrorHours','modelBiasHours','reportedErrorHours',"
                + "'modelCloser','dataOrigin']")).hasToString("[{\"hoursBefore\":6,\"arrivals\":2,\"modelErrorHours\":1.0,"
                        + "\"modelBiasHours\":1.0,\"reportedErrorHours\":2.5,\"modelCloser\":1,\"dataOrigin\":\"LIVE_DIGITRAFFIC\"}]");

        // A simulated ship counts from its own voyage, in a record of its own. The voyage of a live ship does not count
        jdbc.sql("UPDATE voyage SET status = 'ARRIVED', actual_arrival = now() - interval '2 hours' WHERE mmsi IN (2, 3)"
                + " AND status = 'UNDERWAY'").update();
        // 21 minutes before the arrival are 3.5 hours on the simulated clock
        prediction(2, 2.35, 10.5, 7, "SYNTHETIC");
        assertThat(read("eta-accuracy", "$[*]['hoursBefore','arrivals','modelErrorHours','dataOrigin']")).hasToString(
                "[{\"hoursBefore\":6,\"arrivals\":2,\"modelErrorHours\":1.0,\"dataOrigin\":\"LIVE_DIGITRAFFIC\"},"
                        + "{\"hoursBefore\":3,\"arrivals\":1,\"modelErrorHours\":7.0,\"dataOrigin\":\"SIMULATED\"}]");
        assertThat(response("v_eta_accuracy.csv").getContentAsString().lines()).hasSize(4);
    }

    @Test
    void congestionTrendKeepsTheSourcesApart() throws Exception {
        assertThat(read("congestion-trend?locode=INMUN", "$[*]['vesselsWaiting','portwatchCalls','dataOrigin']")).hasToString(
                "[{\"vesselsWaiting\":null,\"portwatchCalls\":9,\"dataOrigin\":\"LIVE_OTHER\"},"
                        + "{\"vesselsWaiting\":4,\"portwatchCalls\":null,\"dataOrigin\":\"SIMULATED\"}]");
        assertThat(read("congestion-trend?locode=INMUN&days=2", "$.length()")).isEqualTo(1);
    }

    @Test
    void csvHasEveryViewAndNoFormula() throws Exception {
        for (String view : SqlGuard.VIEWS) {
            reports.recordScores();
            MockHttpServletResponse response = response(view + ".csv");
            assertThat(response.getStatus()).as(view).isEqualTo(200);
            assertThat(response.getContentType()).startsWith("text/csv");
            assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"" + view + ".csv\"");
            List<String> lines = response.getContentAsString().lines().toList();
            assertThat(lines.getFirst()).as(view).contains("data_origin");
            // Its rows need an arrival: see etaAccuracyComparesTheModelWithTheCrewAtTheSameMoment
            assertThat(lines).as(view).hasSizeGreaterThan(view.equals("v_eta_accuracy") ? 0 : 1);
        }
        assertThat(response("v_risk_flat.csv").getContentAsString()).contains("\r\n1,\"'=LATE, \"\"ONE\"\"\",70,26.3,56.8,")
                .contains(",-3.0,50");
    }

    @Test
    void refusesOtherNamesAndPorts() throws Exception {
        for (String unknown : List.of("v_vessel_position.csv", "v_databasechangelog.csv", "v_risk_flat;drop.csv",
                "late-ships?locode=XXABC",
                "congestion-trend?locode=XXABC", "score-history?locode=XXABC")) {
            assertThat(response(unknown).getStatus()).as(unknown).isEqualTo(404);
        }
        for (String invalid : List.of("vessel.csv", "late-ships", "late-ships?locode=x",
                "congestion-trend?locode=INMUN&days=91", "score-history?days=366")) {
            assertThat(response(invalid).getStatus()).as(invalid).isEqualTo(400);
        }
    }

    @Test
    void theBiUserReadsTheViewsAndNothingElse() throws Exception {
        try (Connection reader = DriverManager.getConnection(postgres.getJdbcUrl(), "bi_reader", "it's a test")) {
            for (String view : SqlGuard.VIEWS) {
                reader.createStatement().executeQuery("SELECT * FROM " + view);
            }
            for (String refused : new String[] {"SELECT * FROM public.vessel", "SELECT * FROM public.risk_daily",
                "SELECT * FROM public.audit_log", "SELECT * FROM pg_authid", "SELECT public.fn_purge_old_positions(1)",
                "BEGIN READ WRITE; CREATE TABLE reporting.x (i int)",
                "BEGIN READ WRITE; DELETE FROM public.vessel"}) {
                assertThatThrownBy(() -> reader.createStatement().execute(refused)).as(refused)
                        .isInstanceOf(SQLException.class).hasMessageContaining("permission denied");
                reader.createStatement().execute("ROLLBACK");
            }
        }
        // Without its password, the training user stays locked out
        assertThat(jdbc.sql("SELECT rolcanlogin FROM pg_roles WHERE rolname = 'ml_reader'").query(Boolean.class).single())
                .isFalse();
    }
}
