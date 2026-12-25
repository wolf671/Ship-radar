package com.shipradar.vessel.api;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.api.RiskScore;

/** @param position null when the vessel was not seen in the last 24 hours, never null in lists */
public record VesselSummary(int mmsi, String name, Integer shipType, Double lengthM, Position position,
        RiskScore risk, DataOrigin dataOrigin) {
}
