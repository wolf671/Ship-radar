package com.shipradar.ingest.domain;

import com.shipradar.common.domain.DataOrigin;
import java.time.Instant;

/**
 * One position. sog in knots, cog and heading in degrees. May hold AIS "not available" values until normalised.
 *
 * @param source who heard the ship. Required for LIVE_OTHER, otherwise null
 */
public record PositionReport(int mmsi, Instant ts, double lat, double lon, Double sog, Double cog, Integer heading,
        Integer navStatus, DataOrigin origin, String source) implements AisMessage {

    public PositionReport(int mmsi, Instant ts, double lat, double lon, Double sog, Double cog, Integer heading,
            Integer navStatus, DataOrigin origin) {
        this(mmsi, ts, lat, lon, sog, cog, heading, navStatus, origin, null);
    }
}
