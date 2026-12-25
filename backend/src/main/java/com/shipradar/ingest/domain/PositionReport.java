package com.shipradar.ingest.domain;

import com.shipradar.common.domain.DataOrigin;
import java.time.Instant;

/** One position. sog in knots, cog and heading in degrees. May hold AIS "not available" values until normalised. */
public record PositionReport(int mmsi, Instant ts, double lat, double lon, Double sog, Double cog, Integer heading,
        Integer navStatus, DataOrigin origin) implements AisMessage {
}
