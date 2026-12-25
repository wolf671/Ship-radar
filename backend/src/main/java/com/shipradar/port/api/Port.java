package com.shipradar.port.api;

import com.shipradar.common.domain.DataOrigin;

/** @param dataOrigin origin of the index, null while the index is null */
public record Port(String locode, String name, String country, double lat, double lon, Double congestionIdx,
        String source, DataOrigin dataOrigin) {
}
