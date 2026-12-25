package com.shipradar.language.infrastructure;

import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.status;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.shipradar.common.domain.DataOrigin;
import com.shipradar.language.api.LanguageProvider;
import com.shipradar.language.application.LanguageModel;
import com.shipradar.language.application.LanguageModel.Headline;
import com.shipradar.language.application.LanguageModel.Sentence;
import com.shipradar.language.application.LanguageModel.SqlDraft;
import com.shipradar.language.application.LanguageModel.Tags;
import com.shipradar.risk.api.RiskScore;
import com.shipradar.risk.application.MlScorer.MlUnavailableException;
import com.shipradar.risk.application.RiskProperties;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.risk.domain.Scorer;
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
import tools.jackson.databind.json.JsonMapper;

class MlLanguageClientTest {

    private static final RiskScore SCORE = new RiskScore(Instant.EPOCH, 72, RiskLevel.HIGH, Map.of("weather", 72.0),
            "Storm", 14.5, 2.5, List.of("Waves"), DataOrigin.SYNTHETIC, false, List.of(), "rule-2+v1", Scorer.ML,
            DataOrigin.SIMULATED);
    private static final List<Headline> NEWS = List.of(new Headline("1", "Strike", "a.example"), new Headline("2", "Cup", null));
    private static final String TAGS = """
            {"results": [{"id": "1", "relevant": true, "locations": ["INNSA"], "category": "LABOUR", "severity": 0.5},
                         {"id": "2", "relevant": false, "locations": [], "category": "OTHER", "severity": 0}],
             "provider": "anthropic"}""";

    private static WireMockServer ml;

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

    private static LanguageModel client() {
        return new MlLanguageClient(RestClient.builder(),
                new MlProperties(URI.create(ml.baseUrl()), Duration.ofSeconds(1), Duration.ofMillis(500)),
                new RiskProperties(true, Duration.ofSeconds(1), Duration.ofSeconds(1), Duration.ofMillis(1),
                        Duration.ofSeconds(30)));
    }

    private static void answer(String json) {
        ml.stubFor(post(anyUrl()).willReturn(okJson(json)));
    }

    /** The request must have exactly the fields of the contract. @param schema null when it has no name there */
    private static JsonNode sent(String path, String schema) throws Exception {
        var request = ml.getAllServeEvents().getFirst().getRequest();
        assertThat(request.getUrl()).isEqualTo(path);
        JsonNode body = new JsonMapper().readTree(request.getBodyAsString());
        if (schema != null) {
            assertFields(body, schema);
        }
        return body;
    }

    @SuppressWarnings("unchecked")
    private static void assertFields(JsonNode node, String schema) throws Exception {
        Map<String, Map<String, Map<String, Map<String, Object>>>> contract =
                new Yaml().load(Files.readString(Path.of("../contracts/ml-api.yaml")));
        assertThat(node.propertyNames()).as(schema).containsExactlyInAnyOrderElementsOf(((Map<String, Object>)
                contract.get("components").get("schemas").get(schema).get("properties")).keySet());
    }

    @Test
    void explains() throws Exception {
        answer("{\"mmsi\": 7, \"explanation\": \"Rough seas.\", \"provider\": \"anthropic\"}");

        assertThat(client().explain(7, "x".repeat(150), null, SCORE))
                .isEqualTo(new Sentence("Rough seas.", LanguageProvider.ANTHROPIC));
        JsonNode sent = sent("/v1/explain", "ExplainRequest");
        assertFields(sent.path("score"), "ScoreResult");
        assertThat(sent.path("name").asString()).hasSize(100);
    }

    @Test
    void tagsNews() throws Exception {
        answer(TAGS);

        assertThat(client().tag(NEWS).results()).containsExactly(
                new Tags("1", true, List.of("INNSA"), "LABOUR", 0.5), new Tags("2", false, List.of(), "OTHER", 0));
        assertFields(sent("/v1/news/tag", null).path("items").path(0), "NewsItem");
    }

    @Test
    void draftsSql() throws Exception {
        answer("{\"sql\": null, \"explanation\": \"No.\", \"provider\": \"template\"}");

        assertThat(client().draftSql("q", "views", List.of("count")))
                .isEqualTo(new SqlDraft(null, "No.", LanguageProvider.TEMPLATE));
        sent("/v1/ask/sql", "AskSqlRequest");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "<html>", "{}", "null", "order", "missing", "severity", "provider"})
    void refusesUnusableAnswers(String body) {
        answer(switch (body) {
            case "order" -> TAGS.replace("\"id\": \"1\"", "\"id\": \"3\"");
            case "missing" -> "{\"results\": [], \"provider\": \"template\"}";
            case "severity" -> TAGS.replace("0.5", "5");
            case "provider" -> TAGS.replace("anthropic", "someone");
            default -> body;
        });

        assertThatThrownBy(() -> client().tag(NEWS)).isInstanceOf(MlUnavailableException.class)
                .hasMessage("ml sent an invalid answer");
    }

    @Test
    void errorsAndTimeoutsMeanUnavailable() {
        ml.stubFor(post(anyUrl()).willReturn(status(504)));
        assertThatThrownBy(() -> client().tag(NEWS)).isInstanceOf(MlUnavailableException.class).hasMessageContaining("504");
        ml.stubFor(post(anyUrl()).willReturn(okJson(TAGS).withFixedDelay(2000)));
        assertThatThrownBy(() -> client().tag(NEWS)).isInstanceOf(MlUnavailableException.class)
                .hasMessageContaining("did not answer in time");
    }
}
