package com.shipradar.vessel.api;

import com.shipradar.common.domain.DataOrigin;
import java.time.Instant;

/** @param source who heard the ship, only for LIVE_OTHER */
public record Position(Instant ts, double lat, double lon, Double sog, Double cog, Integer navStatus,
        String source, DataOrigin dataOrigin) {
}
