package com.shipradar.risk.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.risk.domain.JavaRuleScorer;
import com.shipradar.risk.domain.RiskWeights;
import com.shipradar.risk.domain.Score;
import com.shipradar.risk.domain.Scorer;
import com.shipradar.risk.domain.VesselFeatures;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** ml/tests/test_rules.py checks the same file. */
class RuleVectorsTest {

    private static final JsonMapper JSON =
            MlScoringClient.JSON.rebuild().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
    private static final JsonNode VECTORS =
            JSON.readTree(Path.of("../contracts/test-vectors/rule_score.json").toFile());

    static Stream<Arguments> scores() {
        return cases("scores");
    }

    static Stream<Arguments> anomalies() {
        return cases("anomalies");
    }

    private static Stream<Arguments> cases(String list) {
        return VECTORS.path(list).valueStream().map(c -> Arguments.of(c.path("name").asString(), c));
    }

    private static VesselFeatures vessel(JsonNode vector) {
        ObjectNode features = (ObjectNode) JSON.readTree(
                "{\"mmsi\": 7, \"ts\": \"2026-01-01T00:00:00Z\", \"lat\": 0, \"lon\": 0}");
        features.setAll((ObjectNode) vector.path("features"));
        return JSON.treeToValue(features, VesselFeatures.class);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource
    void scores(String name, JsonNode vector) {
        JsonNode weights = vector.has("weights") ? vector.path("weights") : VECTORS.path("default_weights");
        JsonNode expected = vector.path("expected");

        Score score = JavaRuleScorer.score(vessel(vector), JSON.treeToValue(weights, RiskWeights.class));

        assertThat(score.riskScore()).isEqualTo(expected.path("risk_score").asDouble());
        assertThat(score.riskLevel()).hasToString(expected.path("risk_level").asString());
        assertThat(score.topReason()).isEqualTo(expected.path("top_reason").asString());
        assertThat(score.components()).isEqualTo(
                JSON.convertValue(expected.path("components"), new TypeReference<Map<String, Double>>() {
                }));
        assertThat(score.etaHours()).isEqualTo(number(expected.path("eta_hours")));
        assertThat(score.delayHours()).isEqualTo(number(expected.path("delay_hours")));
        assertThat(score.etaReasons()).isEmpty();
        assertThat(score.etaModelOrigin()).isNull();
        assertThat(score.scorer()).isEqualTo(Scorer.RULE_FALLBACK);
        assertThat(score.modelVersion()).isEqualTo(VECTORS.path("model_version").asString());
        assertThat(score.mmsi()).isEqualTo(7);
    }

    private static Double number(JsonNode value) {
        return value.isNull() ? null : value.asDouble();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource
    void anomalies(String name, JsonNode vector) {
        List<String> expected = vector.path("expected").valueStream().map(JsonNode::asString).toList();

        Score score = JavaRuleScorer.score(vessel(vector), RiskWeights.DEFAULT);

        assertThat(score.anomalyReasons()).isEqualTo(expected);
        assertThat(score.anomalyFlag()).isEqualTo(!expected.isEmpty());
    }

    @Test
    void defaultWeightsAreTheSharedOnes() {
        assertThat(JSON.treeToValue(VECTORS.path("default_weights"), RiskWeights.class)).isEqualTo(RiskWeights.DEFAULT);
    }
}
