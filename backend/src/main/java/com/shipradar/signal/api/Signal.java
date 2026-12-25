package com.shipradar.signal.api;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.signal.domain.SignalType;
import java.time.Instant;
import java.time.LocalDate;

/**
 * @param title text from the provider, untrusted
 * @param url page about the event, http or https
 * @param asOf last day the data covers, for sources that publish with a delay
 */
public record Signal(long id, SignalType type, String source, double severity, String title, Double lat, Double lon,
        String relatedLocode, String relatedChokepoint, Instant validFrom, Instant validTo, String url,
        LocalDate asOf, DataOrigin dataOrigin) {
}
