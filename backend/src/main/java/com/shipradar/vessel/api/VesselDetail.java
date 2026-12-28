package com.shipradar.vessel.api;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.time.Instant;

/**
 * @param destLocode port of the current voyage
 * @param remainingNm along the sea route, from the latest score. Null when unknown
 * @param simulatedClock null for real vessels
 * @param predictedEta our own estimate for the current voyage, from the latest score
 */
public record VesselDetail(@JsonUnwrapped VesselSummary summary, Integer imo, String callSign, Double widthM,
        Double draughtM, String destination, String destLocode, Double remainingNm, SimulatedClock simulatedClock,
        Instant reportedEta, Instant predictedEta) {
}
