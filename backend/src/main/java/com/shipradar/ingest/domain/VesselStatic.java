package com.shipradar.ingest.domain;

import com.shipradar.common.domain.DataOrigin;
import java.time.Instant;

/** Static and voyage data as the crew entered it. Units are metres; adapters convert before creating one. */
public record VesselStatic(int mmsi, Integer imo, String name, String callSign, Integer shipType, Double lengthM,
        Double widthM, Double draughtM, String destination, Instant reportedEta, DataOrigin origin)
        implements AisMessage {
}
