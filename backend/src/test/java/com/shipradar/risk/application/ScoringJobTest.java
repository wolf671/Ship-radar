package com.shipradar.risk.application;

import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.shipradar.DatabaseTest;
import com.shipradar.risk.domain.RiskWeights;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** The job on a real database, with an ml that stops and comes back on the same address. */
@DatabaseTest
@Transactional
class ScoringJobTest {

    private static final int MMSI = 111000333;
    private static final int PORT;
    private static WireMockServer ml;

    static {
        ml = new WireMockServer(wireMockConfig().dynamicPort());
        ml.start();
        PORT = ml.port();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("shipradar.ml.base-url", () -> "http://localhost:" + PORT);
        registry.add("shipradar.risk.open-for", () -> "1s");
        registry.add("shipradar.risk.retry-delay", () -> "1ms");
    }

    @Autowired
    private ScoringJob job;

    @Autowired
    private RiskStore store;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private MockMvc mvc;

    @BeforeEach
    void vesselInAStorm() {
        startMl();
        jdbc.sql("INSERT INTO vessel (mmsi, data_origin) VALUES (" + MMSI + ", 'SIMULATED')").update();
        jdbc.sql("INSERT INTO vessel_position (mmsi, ts, lat, lon, sog, nav_status, data_origin)"
                + " VALUES (" + MMSI + ", now(), 12.7, 43.3, 0.1, 1, 'SIMULATED')").update();
        jdbc.sql("""
                INSERT INTO signal_event (type, source, external_id, severity, title, lat, lon, related_chokepoint,
                                          valid_from, valid_to, payload, data_origin)
                VALUES ('WEATHER', 't', '1', 1, 't', 12.7, 43.3, NULL, now(), now() + interval '1 hour',
                        '{"waveHeightM": 6.5, "windMs": 24}', 'SIMULATED'),
                       ('CHOKEPOINT', 't', '2', 1, 't', 12.7, 43.3, 'bab_el_mandeb', now(), now() + interval '1 hour',
                        NULL, 'SIMULATED')
                """).update();
    }

    @AfterEach
    void stopMl() {
        ml.stop();
    }

    private static void startMl() {
        if (ml.isRunning()) {
            ml.stop();
        }
        ml = new WireMockServer(wireMockConfig().port(PORT));
        ml.start();
        ml.stubFor(post(anyUrl()).willReturn(okJson("""
                {"results": [{"mmsi": 111000333, "risk_score": 40, "risk_level": "MEDIUM",
                  "components": {"weather": 20, "chokepoint": 20}, "top_reason": "From ml", "eta_hours": null,
                  "delay_hours": null, "eta_reasons": [], "eta_model_origin": null, "anomaly_flag": false,
                  "anomaly_reasons": [], "model_version": "rule-2",
                  "scorer": "RULE"}]}""")));
    }

    private List<Map<String, Object>> scores() {
        return jdbc.sql("SELECT scorer, risk_score, risk_level, top_reason, data_origin FROM risk_score"
                + " WHERE mmsi = " + MMSI + " ORDER BY id").query().listOfRows();
    }

    @Test
    void scoresContinueWithoutMlAndReturnToItAfterwards() throws Exception {
        job.run();
        assertThat(scores()).containsExactly(Map.of("scorer", "RULE", "risk_score", 40.0, "risk_level", "MEDIUM",
                "top_reason", "From ml", "data_origin", "SIMULATED"));

        ml.stop();
        job.run();
        job.run();
        assertThat(scores()).hasSize(3);
        assertThat(scores().subList(1, 3)).allSatisfy(score -> assertThat(score).isEqualTo(Map.of("scorer",
                "RULE_FALLBACK", "risk_score", 34.0, "risk_level", "LOW", "top_reason",
                "Rough weather: waves up to 6.5 m, wind up to 24 m/s", "data_origin", "SIMULATED")));

        startMl();
        job.run();
        assertThat(scores().getLast()).as("the circuit is still open").containsEntry("scorer", "RULE_FALLBACK");
        Thread.sleep(Duration.ofMillis(1100));
        job.run();
        assertThat(scores().getLast()).containsEntry("scorer", "RULE");

        mvc.perform(get("/api/v1/vessels/" + MMSI + "/scores")).andExpect(jsonPath("$.length()").value(5));
        mvc.perform(get("/api/v1/risk/top")).andExpect(jsonPath("$[0].risk.scorer").value("RULE"));
    }

    @Test
    void theVesselShowsTheArrivalPredictedByTheModel() throws Exception {
        jdbc.sql("INSERT INTO voyage (mmsi, dest_locode, started_at, status, data_origin)"
                + " VALUES (" + MMSI + ", 'LKCMB', now(), 'UNDERWAY', 'SIMULATED')").update();
        ml.stubFor(post(anyUrl()).willReturn(okJson("""
                {"results": [{"mmsi": 111000333, "risk_score": 40, "risk_level": "MEDIUM", "components": {},
                  "top_reason": "Late", "eta_hours": 30.5, "delay_hours": 6.25,
                  "eta_reasons": ["120 nm left to sail: 35.2 h shorter"], "eta_model_origin": "SYNTHETIC",
                  "anomaly_flag": false, "anomaly_reasons": [], "model_version": "rule-2+v1", "scorer": "ML"}]}""")));

        job.run();

        mvc.perform(get("/api/v1/vessels/" + MMSI)).andExpect(jsonPath("$.predictedEta").isNotEmpty())
                .andExpect(jsonPath("$.risk.scorer").value("ML"))
                .andExpect(jsonPath("$.risk.modelVersion").value("rule-2+v1"))
                .andExpect(jsonPath("$.risk.delayHours").value(6.25))
                .andExpect(jsonPath("$.risk.etaModelOrigin").value("SYNTHETIC"))
                .andExpect(jsonPath("$.risk.etaReasons[0]").value("120 nm left to sail: 35.2 h shorter"))
                .andExpect(jsonPath("$.risk.dataOrigin").value("SIMULATED"));

        jdbc.sql("UPDATE voyage SET status = 'ARRIVED' WHERE mmsi = " + MMSI).update();
        mvc.perform(get("/api/v1/vessels/" + MMSI)).andExpect(jsonPath("$.predictedEta").isEmpty());
    }

    @Test
    void weightsComeFromTheConfigurationAndInvalidOnesAreIgnored() {
        setWeights("{\"congestion\": 0, \"weather\": 1, \"chokepoint\": 0, \"speed_drop\": 0, \"news\": 0, \"disaster\": 0, \"predicted_delay\": 0}");
        job.run();
        ml.verify(1, postRequestedFor(anyUrl())
                .withRequestBody(matchingJsonPath("$.weights.weather", equalTo("1.0"))));
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE table_name = 'app_config' AND operation = 'U'"
                + " AND row_pk = 'risk.weights' AND changed_at >= now()").query(Integer.class).single()).isEqualTo(1);

        for (String invalid : List.of("{}", "[]", "{\"weather\": 1}", "\"text\"",
                // The six weights before the predicted delay existed
                "{\"congestion\": 0, \"weather\": 1, \"chokepoint\": 0, \"speed_drop\": 0, \"news\": 0, \"disaster\": 0}",
                "{\"congestion\": 1, \"weather\": 1, \"chokepoint\": 0, \"speed_drop\": 0, \"news\": 0, \"disaster\": 0, \"predicted_delay\": 0}")) {
            setWeights(invalid);
            assertThat(store.weights()).as(invalid).isEqualTo(RiskWeights.DEFAULT);
        }
    }

    private void setWeights(String value) {
        jdbc.sql("UPDATE app_config SET value = ?::jsonb WHERE key = 'risk.weights'").param(value).update();
    }

    @Test
    void oldScoresAreDeleted() {
        job.run();
        job.run();
        jdbc.sql("UPDATE risk_score SET scored_at = now() - interval '169 hours' WHERE id ="
                + " (SELECT min(id) FROM risk_score WHERE mmsi = " + MMSI + ")").update();

        job.purge();

        assertThat(scores()).hasSize(1);
    }
}
