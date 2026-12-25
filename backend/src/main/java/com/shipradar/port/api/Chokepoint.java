package com.shipradar.port.api;

import com.shipradar.common.domain.DataOrigin;
import java.time.LocalDate;

/**
 * @param asOf last day of the ship counts behind the index
 * @param dataOrigin origin of the index, null while the index is null
 */
public record Chokepoint(String id, String name, double lat, double lon, Double riskIdx, LocalDate asOf,
        String source, DataOrigin dataOrigin) {
}
