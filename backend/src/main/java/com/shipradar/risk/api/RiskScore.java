package com.shipradar.risk.api;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.risk.domain.Scorer;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public record RiskScore(Instant ts, double riskScore, RiskLevel riskLevel, Map<String, Double> components,
        String topReason, Double etaHours, Double delayHours, List<String> etaReasons, DataOrigin etaModelOrigin,
        boolean anomalyFlag, List<String> anomalyReasons, String modelVersion, Scorer scorer, DataOrigin dataOrigin) {
}
