package com.shipradar.signal.api;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.signal.domain.SignalType;
import java.time.Instant;

/** @param title text from the provider, untrusted */
public record Signal(long id, SignalType type, String source, double severity, String title, Double lat, Double lon,
        String relatedLocode, String relatedChokepoint, Instant validFrom, Instant validTo, DataOrigin dataOrigin) {
}
