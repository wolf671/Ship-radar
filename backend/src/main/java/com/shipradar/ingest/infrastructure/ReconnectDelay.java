package com.shipradar.ingest.infrastructure;

import java.time.Duration;

/** Time between two connection attempts. Digitraffic allows 5 MQTT requests per minute and address. */
final class ReconnectDelay {

    static final Duration MIN = Duration.ofSeconds(15);
    static final Duration MAX = Duration.ofMinutes(5);

    private Duration next = MIN;

    /** Doubles after every failure. */
    Duration next() {
        Duration current = next;
        Duration doubled = current.multipliedBy(2);
        next = doubled.compareTo(MAX) > 0 ? MAX : doubled;
        return current;
    }

    void reset() {
        next = MIN;
    }
}
