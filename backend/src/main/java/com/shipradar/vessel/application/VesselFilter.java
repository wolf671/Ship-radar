package com.shipradar.vessel.application;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.domain.RiskLevel;
import java.util.List;

/** Null means no filter. @param bbox minLon, minLat, maxLon, maxLat */
public record VesselFilter(List<Double> bbox, DataOrigin origin, RiskLevel riskLevel) {
}
