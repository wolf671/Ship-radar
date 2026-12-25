package com.shipradar.ingest.application;

import java.time.Instant;

/** @param lastErrorAt null when nothing has gone wrong since the start */
public record ProviderHealth(boolean up, String lastError, Instant lastErrorAt) {
}
