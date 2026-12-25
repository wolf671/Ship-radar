package com.shipradar.vessel.api;

import com.shipradar.common.domain.DataOrigin;
import java.time.Instant;

public record Position(Instant ts, double lat, double lon, Double sog, Double cog, Integer navStatus,
        DataOrigin dataOrigin) {
}
