package com.shipradar.port.api;

import com.shipradar.common.domain.DataOrigin;

/** @param dataOrigin origin of the index, null while the index is null */
public record Chokepoint(String id, String name, double lat, double lon, Double riskIdx, String source,
        DataOrigin dataOrigin) {
}
