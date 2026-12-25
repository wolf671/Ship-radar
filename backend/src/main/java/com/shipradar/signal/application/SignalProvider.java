package com.shipradar.signal.application;

import java.time.Duration;
import java.time.Instant;
import tools.jackson.databind.JsonNode;

/** A source of signals outside this application. */
public interface SignalProvider {

    /** Also the name of the fixture in data/fixtures. */
    String name();

    Duration interval();

    /**
     * Contacts the source. Never called offline.
     *
     * @throws SignalSourceException when the source fails
     */
    SignalBatch fetch(Instant now);

    /** Reads the fixture as if it were {@code recordedAt} now. */
    SignalBatch read(JsonNode fixture, Instant recordedAt);
}
