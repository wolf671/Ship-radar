package com.shipradar.risk.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.application.MlScorer;
import com.shipradar.risk.application.RiskProperties;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.risk.domain.RiskWeights;
import com.shipradar.risk.domain.Score;
import com.shipradar.risk.domain.Scorer;
import com.shipradar.risk.domain.TrainedModel;
import com.shipradar.risk.domain.VesselFeatures;
import com.shipradar.system.infrastructure.MlProperties;
import java.net.http.HttpClient;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

/** Calls {@code POST /v1/score/batch}: one retry, then the circuit breaker decides whether to go on calling. */
@Component
class MlScoringClient implements MlScorer {

    private static final Logger log = LoggerFactory.getLogger(MlScoringClient.class);
    private static final int MAX_FAILURES = 3;

    /** Also separates digits, so that sogMean6h becomes sog_mean_6h. */
    static final JsonMapper JSON = JsonMapper.builder()
            .propertyNamingStrategy(new PropertyNamingStrategies.NamingBase() {
                @Override
                public String translate(String name) {
                    return name.replaceAll("([A-Z]|\\d+)", "_$1").toLowerCase(Locale.ROOT);
                }
            }).build();

    private record Request(List<VesselFeatures> items, RiskWeights weights) {
    }

    private record Response(List<Score> results) {
    }

    private record ModelInfo(EtaModel etaModel) {
    }

    private record EtaModel(String version, Instant trainedAt, DataOrigin dataOrigin, List<String> features,
            Map<String, Object> metricsVsBaselines) {
    }

    private final RestClient client;
    private final RetryTemplate retry;
    private final CircuitBreaker breaker;

    @Autowired
    MlScoringClient(RestClient.Builder builder, MlProperties ml, RiskProperties properties) {
        this(builder, ml, properties, InstantSource.system());
    }

    MlScoringClient(RestClient.Builder builder, MlProperties ml, RiskProperties properties, InstantSource clock) {
        // HTTP/1.1 because uvicorn does not support the h2c upgrade the JDK client tries by default
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1).connectTimeout(properties.connectTimeout()).build());
        factory.setReadTimeout(properties.readTimeout());
        this.client = builder.baseUrl(ml.baseUrl().toString()).requestFactory(factory).build();
        this.retry = new RetryTemplate(RetryPolicy.builder().maxRetries(1).delay(properties.retryDelay())
                .predicate(e -> e instanceof MlUnavailableException failure && failure.temporary()).build());
        this.breaker = new CircuitBreaker(MAX_FAILURES, properties.openFor(), clock);
    }

    @Override
    public List<Score> score(List<VesselFeatures> vessels, RiskWeights weights) {
        byte[] body = JSON.writeValueAsBytes(new Request(vessels, weights));
        try {
            return retry.execute(() -> once(body, vessels));
        } catch (RetryException e) {
            throw e.getCause() instanceof MlUnavailableException unavailable ? unavailable
                    : new MlUnavailableException("Unexpected error: " + e.getCause(), false);
        }
    }

    @Override
    public Optional<TrainedModel> etaModel() {
        try {
            byte[] answer = client.get().uri("/v1/model/info").retrieve().body(byte[].class);
            EtaModel m = answer == null ? null : JSON.readValue(answer, ModelInfo.class).etaModel();
            return Optional.ofNullable(m).map(model -> new TrainedModel(model.version(), "eta_lgbm", model.trainedAt(),
                    model.dataOrigin(), model.metricsVsBaselines(), model.features(), "In use by ml"));
        } catch (RestClientException | JacksonException e) {
            log.debug("ml did not say which model it uses: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private List<Score> once(byte[] body, List<VesselFeatures> vessels) {
        if (!breaker.allows()) {
            throw new MlUnavailableException("ml failed several times and is left alone for a moment", false);
        }
        try {
            byte[] answer = client.post().uri("/v1/score/batch").contentType(MediaType.APPLICATION_JSON).body(body)
                    .retrieve().body(byte[].class);
            List<Score> scores = checked(answer, vessels);
            breaker.succeeded();
            return scores;
        } catch (RestClientResponseException e) {
            breaker.failed();
            throw new MlUnavailableException("ml answered " + e.getStatusCode().value(),
                    e.getStatusCode().is5xxServerError());
        } catch (ResourceAccessException e) {
            breaker.failed();
            throw new MlUnavailableException("ml did not answer in time or could not be reached", true);
        } catch (JacksonException | IllegalArgumentException e) {
            breaker.failed();
            throw new MlUnavailableException("ml sent an invalid answer", false);
        } catch (RuntimeException e) {
            breaker.failed();
            throw e;
        }
    }

    /** One bad value would make the database refuse the scores of all vessels. */
    private static List<Score> checked(byte[] answer, List<VesselFeatures> vessels) {
        List<Score> scores = answer == null ? null : JSON.readValue(answer, Response.class).results();
        if (scores == null || scores.size() != vessels.size()) {
            throw new IllegalArgumentException("Wrong number of results");
        }
        for (int i = 0; i < scores.size(); i++) {
            Score s = scores.get(i);
            if (s == null || s.mmsi() != vessels.get(i).mmsi() || !(s.riskScore() >= 0 && s.riskScore() <= 100)
                    || s.riskLevel() != RiskLevel.of(s.riskScore()) || s.components() == null || s.topReason() == null
                    || s.anomalyReasons() == null || s.etaReasons() == null || s.modelVersion() == null || s.scorer() == null
                    || s.scorer() == Scorer.RULE_FALLBACK || (s.etaHours() != null && !(s.etaHours() >= 0))) {
                throw new IllegalArgumentException("Invalid result");
            }
        }
        return scores;
    }
}
