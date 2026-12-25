package com.shipradar.risk.infrastructure;

import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.status;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.application.MlScorer.MlUnavailableException;
import com.shipradar.risk.application.RiskProperties;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.risk.domain.RiskWeights;
import com.shipradar.risk.domain.Score;
import com.shipradar.risk.domain.Scorer;
import com.shipradar.risk.domain.TrainedModel;
import com.shipradar.risk.domain.VesselFeatures;
import com.shipradar.system.infrastructure.MlProperties;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.client.RestClient;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.JsonNode;

class MlScoringClientTest {

    private static final VesselFeatures VESSEL = new VesselFeatures(230679000, Instant.parse("2026-01-01T00:00:00Z"),
            18.9, 72.8, 9.5, 90.0, 0, 70, 190.0, 10.5, "INNSA", 120.5, 10.0, 0.3, 0.05, 0.4, "INNSA", 3, 2.0, 3.5, 12.5, 0.2,
            "Suez Canal", 0.1, 0.6, 12.0, 41.0, 15.0, 9.0, 27.0, 2.5, new VesselFeatures.Step(0.5, 3, 1, 0.01));
    private static final String RESULT = """
            {"mmsi": 230679000, "risk_score": 42, "risk_level": "MEDIUM", "components": {"weather": 42.0},
             "top_reason": "Storm", "eta_hours": 14.5, "delay_hours": 2.5,
             "eta_reasons": ["120 nm left to sail: 35.2 h shorter"], "eta_model_origin": "SYNTHETIC", "anomaly_flag": true,
             "anomaly_reasons": ["Gap"], "model_version": "rule-2+v1", "scorer": "ML"}""";

    private static WireMockServer ml;
    private Instant now = Instant.parse("2026-01-01T00:00:00Z");

    @BeforeAll
    static void start() {
        ml = new WireMockServer(wireMockConfig().dynamicPort());
        ml.start();
    }

    @AfterAll
    static void stop() {
        ml.stop();
    }

    @BeforeEach
    void reset() {
        ml.resetAll();
    }

    private MlScoringClient client() {
        return client(Duration.ofSeconds(3));
    }

    private MlScoringClient client(Duration readTimeout) {
        return new MlScoringClient(RestClient.builder(), new MlProperties(URI.create(ml.baseUrl()), Duration.ofSeconds(1),
                        Duration.ofSeconds(1)),
                new RiskProperties(true, Duration.ofSeconds(1), readTimeout, Duration.ofMillis(1),
                        Duration.ofSeconds(30)), () -> now);
    }

    private static void answer(String... results) {
        ml.stubFor(post(anyUrl()).willReturn(okJson("{\"results\": [" + String.join(",", results) + "]}")));
    }

    private static void calls(int count) {
        ml.verify(count, postRequestedFor(urlEqualTo("/v1/score/batch")));
    }

    @Test
    void sendsTheFieldsOfTheContractAndReadsTheAnswer() throws Exception {
        answer(RESULT);

        assertThat(client().score(List.of(VESSEL), RiskWeights.DEFAULT)).containsExactly(new Score(230679000, 42,
                RiskLevel.MEDIUM, Map.of("weather", 42.0), "Storm", 14.5, 2.5, List.of("120 nm left to sail: 35.2 h shorter"),
                DataOrigin.SYNTHETIC, true, List.of("Gap"), "rule-2+v1", Scorer.ML));

        JsonNode sent = MlScoringClient.JSON.readTree(ml.getAllServeEvents().getFirst().getRequest().getBodyAsString());
        Map<String, Map<String, Map<String, Map<String, Object>>>> contract =
                new Yaml().load(Files.readString(Path.of("../contracts/ml-api.yaml")));
        for (var part : Map.of("VesselFeatures", sent.path("items").path(0), "Weights", sent.path("weights"),
                "MovementStep", sent.path("items").path(0).path("step")).entrySet()) {
            @SuppressWarnings("unchecked")
            Map<String, Object> properties = (Map<String, Object>)
                    contract.get("components").get("schemas").get(part.getKey()).get("properties");
            assertThat(part.getValue().propertyNames()).as(part.getKey())
                    .containsExactlyInAnyOrderElementsOf(properties.keySet());
        }
        assertThat(sent.path("items").path(0).path("ts").asString()).isEqualTo("2026-01-01T00:00:00Z");
    }

    @Test
    void readsTheEtaModelInUse() {
        ml.stubFor(get("/v1/model/info").willReturn(okJson("""
                {"model_version": "rule-2+v1", "scorer": "ML", "anomaly_model": null,
                 "eta_model": {"version": "v1", "trained_at": "2026-12-25T15:00:00Z", "data_origin": "SYNTHETIC",
                   "train_window": ["2026-01-01", "2026-10-01"], "n_samples": 5, "features": ["sog"],
                   "metrics_vs_baselines": {"all": {"model": {"n": 5, "mae": 1.5, "p90": 3}}}}}""")));

        TrainedModel model = client().etaModel().orElseThrow();

        assertThat(model).extracting(TrainedModel::version, TrainedModel::kind, TrainedModel::trainedAt,
                TrainedModel::dataOrigin, TrainedModel::featureList).containsExactly("v1", "eta_lgbm",
                        Instant.parse("2026-12-25T15:00:00Z"), DataOrigin.SYNTHETIC, List.of("sog"));
        assertThat(model.metrics()).containsKey("all");
    }

    @Test
    void hasNoEtaModelWithoutOneOrWithoutAnAnswer() {
        ml.stubFor(get("/v1/model/info").willReturn(okJson("{\"eta_model\": null}")));
        assertThat(client().etaModel()).isEmpty();
        ml.stubFor(get("/v1/model/info").willReturn(status(500)));
        assertThat(client().etaModel()).isEmpty();
        ml.stubFor(get("/v1/model/info").willReturn(okJson("no json")));
        assertThat(client().etaModel()).isEmpty();
    }

    @Test
    void retriesOnceAfterAServerError() {
        answer(RESULT);
        ml.stubFor(post(anyUrl()).atPriority(1).inScenario("s").whenScenarioStateIs(Scenario.STARTED)
                .willReturn(status(503)).willSetStateTo("works"));

        assertThat(client().score(List.of(VESSEL), RiskWeights.DEFAULT)).hasSize(1);
        calls(2);
    }

    @Test
    void retriesATimeoutOnceAndGivesUp() {
        ml.stubFor(post(anyUrl()).willReturn(okJson("{}").withFixedDelay(1000)));

        assertThatThrownBy(() -> client(Duration.ofMillis(300)).score(List.of(VESSEL), RiskWeights.DEFAULT))
                .isInstanceOf(MlUnavailableException.class).hasMessageContaining("did not answer in time");
        calls(2);
    }

    @Test
    void aRefusalIsNotRetried() {
        ml.stubFor(post(anyUrl()).willReturn(status(422)));

        assertThatThrownBy(() -> client().score(List.of(VESSEL), RiskWeights.DEFAULT))
                .isInstanceOf(MlUnavailableException.class).hasMessageContaining("422");
        calls(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", "<html>", "{}", "{\"results\": []}", "{\"results\": [null]}",
        "{\"results\": [{\"mmsi\": 230679000}]}",
        "other vessel", "level", "range", "fallback"})
    void unusableAnswersAreRefused(String body) {
        String answer = switch (body) {
            case "other vessel" -> "{\"results\": [" + RESULT.replace("230679000", "1") + "]}";
            case "level" -> "{\"results\": [" + RESULT.replace("MEDIUM", "HIGH") + "]}";
            case "range" -> "{\"results\": [" + RESULT.replace("42,", "420,") + "]}";
            case "fallback" -> "{\"results\": [" + RESULT.replace("\"ML\"", "\"RULE_FALLBACK\"") + "]}";
            default -> body;
        };
        ml.stubFor(post(anyUrl()).willReturn(okJson(answer)));

        assertThatThrownBy(() -> client().score(List.of(VESSEL), RiskWeights.DEFAULT))
                .isInstanceOf(MlUnavailableException.class).hasMessage("ml sent an invalid answer");
    }

    @Test
    void leavesMlAloneAfterThreeFailuresAndTriesAgainLater() {
        ml.stubFor(post(anyUrl()).willReturn(status(500)));
        MlScoringClient client = client();
        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> client.score(List.of(VESSEL), RiskWeights.DEFAULT))
                    .isInstanceOf(MlUnavailableException.class);
        }
        calls(3);

        answer(RESULT);
        assertThatThrownBy(() -> client.score(List.of(VESSEL), RiskWeights.DEFAULT))
                .hasMessageContaining("left alone");
        now = now.plusSeconds(30);
        assertThat(client.score(List.of(VESSEL), RiskWeights.DEFAULT)).hasSize(1);
        calls(4);
    }
}
