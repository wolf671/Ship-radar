package com.shipradar.vessel.api;

import java.time.Instant;

/**
 * @param time what the clock of the simulated vessels shows now. Their ETAs are on this clock
 * @param speedup how much faster it runs than the real one
 */
public record SimulatedClock(Instant time, int speedup) {
}
