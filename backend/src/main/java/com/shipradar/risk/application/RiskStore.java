package com.shipradar.risk.application;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.domain.RiskWeights;
import com.shipradar.risk.domain.Score;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

public interface RiskStore {

    record OriginatedScore(Score score, DataOrigin origin, Double remainingNm) {
    }

    /** From app_config. The defaults when they are missing or invalid. */
    RiskWeights weights();

    void save(List<OriginatedScore> scores, Instant scoredAt);

    int deleteOlderThan(Duration age);
}
