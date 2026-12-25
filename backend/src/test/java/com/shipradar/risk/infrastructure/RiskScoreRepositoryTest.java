package com.shipradar.risk.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.DatabaseTest;
import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.risk.domain.Scorer;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

@DatabaseTest
@Transactional
class RiskScoreRepositoryTest {

    @Autowired
    private RiskScoreRepository repository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void jsonAndEnumColumnsSurviveARoundTrip() {
        RiskScoreEntity score = new RiskScoreEntity();
        score.mmsi = 999000001;
        score.scoredAt = Instant.parse("2026-01-01T00:00:00Z");
        score.riskScore = 42.5;
        score.riskLevel = RiskLevel.MEDIUM;
        score.components = Map.of("weather", 22.5, "congestion", 20.0);
        score.topReason = "High waves on the route";
        score.etaReasons = List.of("120 nm left to sail: 35.2 h shorter");
        score.etaModelOrigin = DataOrigin.SYNTHETIC;
        score.anomalyFlag = true;
        score.anomalyReasons = List.of("Sudden stop");
        score.scorer = Scorer.RULE;
        score.modelVersion = "rule-1";
        score.dataOrigin = DataOrigin.SIMULATED;
        Long id = repository.saveAndFlush(score).id;
        entityManager.clear();

        RiskScoreEntity found = repository.findById(id).orElseThrow();
        assertThat(found).isNotSameAs(score).usingRecursiveComparison().isEqualTo(score);
    }
}
