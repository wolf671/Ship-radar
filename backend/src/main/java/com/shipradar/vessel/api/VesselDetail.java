package com.shipradar.vessel.api;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.time.Instant;

/** @param destLocode port of the current voyage */
public record VesselDetail(@JsonUnwrapped VesselSummary summary, Integer imo, String callSign, Double lengthM,
        Double widthM, Double draughtM, String destination, String destLocode, Instant reportedEta) {
}
