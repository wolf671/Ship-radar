package com.shipradar.report.api;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.domain.RiskLevel;
import java.time.Instant;

public record LateShip(int mmsi, String name, Instant reportedEta, Instant predictedEta, double delayHours,
        double riskScore, RiskLevel riskLevel, DataOrigin dataOrigin, DataOrigin etaModelOrigin) {
}
