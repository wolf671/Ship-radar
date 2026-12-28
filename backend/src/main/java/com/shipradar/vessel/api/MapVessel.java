package com.shipradar.vessel.api;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.domain.RiskLevel;

/** Only what the map draws, because there can be thousands. */
public record MapVessel(int mmsi, String name, Double lengthM, double lat, double lon, Double sog, Double cog,
        RiskLevel riskLevel, Double riskScore, DataOrigin dataOrigin) {
}
