package com.shipradar.vessel.application;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.domain.RiskLevel;
import java.util.List;

/**
 * Null means no filter.
 *
 * @param bbox minLon, minLat, maxLon, maxLat
 * @param text a part of the name, or the start of the MMSI
 */
public record VesselFilter(List<Double> bbox, String text, DataOrigin origin, RiskLevel riskLevel) {
}
