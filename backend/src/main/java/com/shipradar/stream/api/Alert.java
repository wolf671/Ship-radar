package com.shipradar.stream.api;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.domain.RiskLevel;
import java.time.Instant;

/** @param id id of the score that raised the alert */
public record Alert(long id, int mmsi, Instant ts, RiskLevel riskLevel, String message, DataOrigin dataOrigin) {
}
