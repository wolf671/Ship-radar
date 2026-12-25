package com.shipradar.ingest.application;

import java.time.Instant;

/** One port call. {@code raw} is the provider's JSON. */
public record PortCall(String sourceId, Integer mmsi, Integer imo, String portLocode, Instant eta, Instant ata,
        Instant etd, Instant atd, String etaSource, String ataSource, String raw) {
}
