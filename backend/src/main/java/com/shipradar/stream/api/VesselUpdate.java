package com.shipradar.stream.api;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.domain.RiskLevel;

/** One vessel in the "positions" event. */
public record VesselUpdate(int mmsi, double lat, double lon, Double sog, Double cog, RiskLevel riskLevel,
        Double riskScore, DataOrigin dataOrigin) {
}
