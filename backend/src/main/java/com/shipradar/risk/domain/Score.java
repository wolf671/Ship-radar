package com.shipradar.risk.domain;

import java.util.List;
import java.util.Map;

/** @param components points per component, by the names of the weights in snake_case */
public record Score(int mmsi, double riskScore, RiskLevel riskLevel, Map<String, Double> components, String topReason,
        Double etaHours, Double delayHours, boolean anomalyFlag, List<String> anomalyReasons, String modelVersion,
        Scorer scorer) {
}
