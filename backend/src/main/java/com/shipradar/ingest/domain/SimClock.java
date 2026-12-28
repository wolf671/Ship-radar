package com.shipradar.ingest.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * The clock of the simulated vessels: it runs {@code speedup} times faster than the real one. Everything a simulated
 * vessel says or is expected to do is in this time: its ETA, the hours to its arrival, the length of an AIS gap. Only the
 * stored timestamps of positions, scores and arrivals are real. The database has the same formula in
 * {@code fn_vessel_time()}.
 *
 * @param real a moment on the real clock
 * @param simulated what the simulated clock showed at that moment
 */
public record SimClock(Instant real, Instant simulated, int speedup) {

    public SimClock {
        if (speedup < 1) {
            throw new IllegalArgumentException("The simulated clock cannot be slower than the real one");
        }
    }

    /** The simulated time at a real time. */
    public Instant at(Instant time) {
        return simulated.plus(Duration.between(real, time).multipliedBy(speedup));
    }
}
