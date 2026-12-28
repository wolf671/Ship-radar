package com.shipradar.risk.infrastructure;

import com.shipradar.risk.application.RiskStore;
import com.shipradar.risk.domain.RiskWeights;
import com.shipradar.risk.domain.Score;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcRiskStore implements RiskStore {

    private static final Logger log = LoggerFactory.getLogger(JdbcRiskStore.class);
    private static final Set<String> COMPONENTS =
            Set.of("congestion", "weather", "chokepoint",
            "speed_drop", "news", "disaster", "predicted_delay");

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    JdbcRiskStore(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public RiskWeights weights() {
        Optional<String> stored = jdbc.queryForList("SELECT value FROM app_config WHERE key = 'risk.weights'",
                String.class).stream().findFirst();
        if (stored.isEmpty()) {
            return RiskWeights.DEFAULT;
        }
        try {
            Map<String, Double> w = json.readValue(stored.get(), new TypeReference<Map<String, Double>>() {
            });
            if (!w.keySet().equals(COMPONENTS) || w.containsValue(null)) {
                throw new IllegalArgumentException("Expected exactly " + COMPONENTS);
            }
            return new RiskWeights(w.get("congestion"), w.get("weather"), w.get("chokepoint"), w.get("speed_drop"),
                    w.get("news"), w.get("disaster"), w.get("predicted_delay"));
        } catch (JacksonException | IllegalArgumentException e) {
            log.error("risk.weights in app_config is invalid, using the default weights: {}", e.getMessage());
            return RiskWeights.DEFAULT;
        }
    }

    @Override
    @Transactional
    public void save(List<OriginatedScore> scores, Instant scoredAt) {
        OffsetDateTime at = scoredAt.atOffset(ZoneOffset.UTC);
        jdbc.batchUpdate("""
                INSERT INTO risk_score (mmsi, scored_at, risk_score, risk_level, components, top_reason, eta_hours,
                                        delay_hours, eta_reasons, eta_model_origin, anomaly_flag, anomaly_reasons, scorer,
                                        model_version, data_origin, remaining_nm, position_source)
                VALUES (?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?::jsonb, ?, ?, ?::jsonb, ?, ?, ?, ?,
                        CASE WHEN ? = 'LIVE_OTHER' THEN (SELECT coalesce(position_source, 'openwaters') FROM vessel WHERE mmsi = ?) END)
                """, scores, 500, (statement, item) -> {
                    Score s = item.score();
                    Object[] values = {s.mmsi(), at, s.riskScore(), s.riskLevel().name(),
                        json.writeValueAsString(s.components()), s.topReason(), s.etaHours(), s.delayHours(),
                        json.writeValueAsString(s.etaReasons()),
                        s.etaModelOrigin() == null ? null : s.etaModelOrigin().name(),
                        s.anomalyFlag(), json.writeValueAsString(s.anomalyReasons()), s.scorer().name(),
                        s.modelVersion(), item.origin().name(), item.remainingNm(),
                        item.origin().name(), s.mmsi()};
                    for (int i = 0; i < values.length; i++) {
                        statement.setObject(i + 1, values[i]);
                    }
                });
    }

    @Override
    public int deleteOlderThan(Duration age) {
        // Ships from Open Waters AIS are many, so their scores are kept as long as their positions
        return jdbc.update("""
                DELETE FROM risk_score WHERE scored_at < now() - make_interval(secs => ?)
                    OR data_origin = 'LIVE_OTHER' AND scored_at < now() - interval '72 hours'
                """, (double) age.toSeconds());
    }
}
