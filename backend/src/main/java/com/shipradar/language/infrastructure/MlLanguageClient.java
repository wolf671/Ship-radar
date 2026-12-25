package com.shipradar.language.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.language.application.LanguageModel;
import com.shipradar.risk.api.RiskScore;
import com.shipradar.risk.application.MlScorer.MlUnavailableException;
import com.shipradar.risk.application.RiskProperties;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.risk.domain.Scorer;
import com.shipradar.system.infrastructure.MlProperties;
import java.net.http.HttpClient;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

/** Calls ml without retries: a person waits for most of these answers, and an LLM may already have taken 8 seconds. */
@Component
class MlLanguageClient implements LanguageModel {

    private static final JsonMapper JSON =
            JsonMapper.builder().propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE).build();
    private static final int MAX_AIS_TEXT = 100;

    private record ExplainRequest(String name, String destination, Score score) {
    }

    /** ScoreResult in contracts/ml-api.yaml. */
    private record Score(int mmsi, double riskScore, RiskLevel riskLevel, Map<String, Double> components, String topReason,
            Double etaHours, Double delayHours, List<String> etaReasons, DataOrigin etaModelOrigin, boolean anomalyFlag,
            List<String> anomalyReasons, String modelVersion, Scorer scorer) {
    }

    private record NewsRequest(List<Headline> items) {
    }

    private record SqlRequest(String question, String views, List<String> functions) {
    }

    private final RestClient client;

    MlLanguageClient(RestClient.Builder builder, MlProperties ml, RiskProperties risk) {
        // HTTP/1.1 because uvicorn does not support the h2c upgrade the JDK client tries by default
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1).connectTimeout(risk.connectTimeout()).build());
        factory.setReadTimeout(ml.languageTimeout());
        this.client = builder.baseUrl(ml.baseUrl().toString()).requestFactory(factory).build();
    }

    @Override
    public Sentence explain(int mmsi, String name, String destination, RiskScore s) {
        Score score = new Score(mmsi, s.riskScore(), s.riskLevel(), s.components(), s.topReason(), s.etaHours(),
                s.delayHours(), s.etaReasons(), s.etaModelOrigin(), s.anomalyFlag(), s.anomalyReasons(), s.modelVersion(),
                s.scorer());
        return post("/v1/explain", new ExplainRequest(shortened(name), shortened(destination), score), Sentence.class,
                a -> a.explanation() != null && !a.explanation().isBlank() && a.provider() != null);
    }

    @Override
    public TaggedNews tag(List<Headline> headlines) {
        return post("/v1/news/tag", new NewsRequest(headlines), TaggedNews.class, a -> a.provider() != null
                && a.results() != null
                && a.results().stream().allMatch(t -> t.locations() != null && t.category() != null
                        && t.severity() >= 0 && t.severity() <= 1)
                && a.results().stream().map(Tags::id).toList().equals(headlines.stream().map(Headline::id).toList()));
    }

    @Override
    public SqlDraft draftSql(String question, String views, List<String> functions) {
        return post("/v1/ask/sql", new SqlRequest(question, views, functions), SqlDraft.class,
                a -> a.explanation() != null && a.provider() != null);
    }

    private <T> T post(String path, Object request, Class<T> type, Predicate<T> valid) {
        try {
            byte[] answer = client.post().uri(path).contentType(MediaType.APPLICATION_JSON)
                    .body(JSON.writeValueAsBytes(request)).retrieve().body(byte[].class);
            T result = answer == null ? null : JSON.readValue(answer, type);
            if (result == null || !valid.test(result)) {
                throw new MlUnavailableException("ml sent an invalid answer", false);
            }
            return result;
        } catch (RestClientResponseException e) {
            throw new MlUnavailableException("ml answered " + e.getStatusCode().value(), false);
        } catch (RestClientException e) {
            throw new MlUnavailableException("ml did not answer in time or could not be reached", true);
        } catch (JacksonException e) {
            throw new MlUnavailableException("ml sent an invalid answer", false);
        }
    }

    private static String shortened(String text) {
        return text == null || text.length() <= MAX_AIS_TEXT ? text : text.substring(0, MAX_AIS_TEXT);
    }
}
