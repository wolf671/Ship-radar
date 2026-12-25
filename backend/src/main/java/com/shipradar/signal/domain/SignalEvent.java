package com.shipradar.signal.domain;

import com.shipradar.common.domain.DataOrigin;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * One event from a source.
 *
 * @param externalId stable per source, so that a later run updates the event
 * @param lat null to use the position of the related port or chokepoint
 * @param locode related port or null
 * @param chokepoint related chokepoint or null
 * @param payload details that only this source has. {@code url} and {@code asOf} are part of the API
 */
public record SignalEvent(SignalType type, String externalId, double severity, String title, Double lat, Double lon,
        String locode, String chokepoint, Instant validFrom, Instant validTo, Map<String, Object> payload,
        DataOrigin origin) {

    /** Moves a recorded event to the present. */
    public SignalEvent shifted(Duration by) {
        return new SignalEvent(type, externalId, severity, title, lat, lon, locode, chokepoint, validFrom.plus(by),
                validTo.plus(by), payload, origin);
    }
}
