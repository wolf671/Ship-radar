package com.shipradar.risk.infrastructure;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;

/** Stops calls for a while after several failures in a row. Then one call may try, and closes it or opens it again. */
final class CircuitBreaker {

    private final int maxFailures;
    private final Duration openFor;
    private final InstantSource clock;
    private int failures;
    private Instant openUntil = Instant.MIN;

    CircuitBreaker(int maxFailures, Duration openFor, InstantSource clock) {
        this.maxFailures = maxFailures;
        this.openFor = openFor;
        this.clock = clock;
    }

    synchronized boolean allows() {
        if (failures < maxFailures) {
            return true;
        }
        Instant now = clock.instant();
        if (now.isBefore(openUntil)) {
            return false;
        }
        // Others wait until this try has a result
        openUntil = now.plus(openFor);
        return true;
    }

    synchronized void succeeded() {
        failures = 0;
    }

    synchronized void failed() {
        failures++;
        if (failures >= maxFailures) {
            openUntil = clock.instant().plus(openFor);
        }
    }
}
