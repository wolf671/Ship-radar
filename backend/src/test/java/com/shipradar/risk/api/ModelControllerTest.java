package com.shipradar.risk.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.shipradar.DatabaseTest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** What needs a secret from .env: the admin endpoint and the login of the training scripts. */
@DatabaseTest
@TestPropertySource(properties = {"shipradar.admin.token=test-token",
    "shipradar.admin.ml-reader-password=it's a test"})
class ModelControllerTest {

    private static final String MODEL = """
            {"version": "20261225-1500-abc1234", "kind": "eta_lgbm", "trainedAt": "2026-12-25T15:00:00Z",
             "dataOrigin": "SYNTHETIC", "metrics": {"all": {"model": {"mae": 1.5}}}, "featureList": ["sog"]}""";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private PostgreSQLContainer postgres;

    private int register(String token, String body) throws Exception {
        var request = post("/api/v1/admin/models").contentType(MediaType.APPLICATION_JSON).content(body);
        if (token != null) {
            request.header("Authorization", token);
        }
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    @Test
    void recordsAModelOnceAndOnlyWithTheToken() throws Exception {
        assertThat(register(null, MODEL)).isEqualTo(401);
        assertThat(register("Bearer wrong", MODEL)).isEqualTo(401);
        assertThat(register("test-token", MODEL)).isEqualTo(401);
        assertThat(jdbc.sql("SELECT count(*) FROM model_registry").query(Integer.class).single()).isZero();

        assertThat(register("Bearer test-token", MODEL)).isEqualTo(201);
        assertThat(register("Bearer test-token", MODEL.replace("1.5", "0.1"))).isEqualTo(409);
        assertThat(jdbc.sql("SELECT kind, data_origin, metrics #>> '{all,model,mae}' AS mae, feature_list ->> 0 AS feature"
                + " FROM model_registry").query().singleRow()).isEqualTo(
                        Map.of("kind", "eta_lgbm", "data_origin", "SYNTHETIC", "mae", "1.5", "feature", "sog"));
    }

    @Test
    void refusesInvalidModels() throws Exception {
        for (String invalid : new String[] {"{}", "x", MODEL.replace("SYNTHETIC", "LIVE_OTHER"),
            MODEL.replace("SYNTHETIC", "REAL"), MODEL.replace("[\"sog\"]", "[]"), MODEL.replace("20261225-", "../")}) {
            assertThat(register("Bearer test-token", invalid)).as(invalid).isEqualTo(400);
        }
    }

    @Test
    void trainingScriptsReadOnlyWhatTheyNeed() throws Exception {
        try (Connection reader = DriverManager.getConnection(postgres.getJdbcUrl(), "ml_reader", "it's a test")) {
            for (String allowed : new String[] {"SELECT * FROM eta_sample", "SELECT mmsi, imo FROM vessel",
                "SELECT id, port_locode, mmsi, imo, eta, ata FROM port_call"}) {
                reader.createStatement().executeQuery(allowed);
            }
            for (String refused : new String[] {"SELECT name FROM vessel", "SELECT raw FROM port_call",
                "SELECT * FROM app_config", "SELECT * FROM risk_score",
                "BEGIN READ WRITE; DELETE FROM eta_sample"}) {
                assertThatThrownBy(() -> reader.createStatement().execute(refused)).as(refused)
                        .isInstanceOf(SQLException.class).hasMessageContaining("permission denied");
                reader.createStatement().execute("ROLLBACK");
            }
        }
    }
}
