package com.shipradar.risk.domain;

import com.shipradar.common.domain.DataOrigin;
import java.util.List;
import java.util.Map;

/**
 * @param components points per component, by the names of the weights in snake_case
 * @param etaReasons what moved the prediction of the ETA model most. Empty when it was not used
 * @param etaModelOrigin what the ETA model was trained on. Null when it was not used
 */
public record Score(int mmsi, double riskScore, RiskLevel riskLevel, Map<String, Double> components, String topReason,
        Double etaHours, Double delayHours, List<String> etaReasons, DataOrigin etaModelOrigin, boolean anomalyFlag,
        List<String> anomalyReasons, String modelVersion, Scorer scorer) {
}
