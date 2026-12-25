package com.shipradar.vessel.api;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.time.Instant;

/**
 * @param destLocode port of the current voyage
 * @param predictedEta our own estimate for the current voyage, from the latest score
 */
public record VesselDetail(@JsonUnwrapped VesselSummary summary, Integer imo, String callSign, Double widthM,
        Double draughtM, String destination, String destLocode, Instant reportedEta, Instant predictedEta) {
}
