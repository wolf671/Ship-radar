package com.shipradar.system.api;

import java.time.Instant;
import java.util.List;

/** @param dataSources empty when the database is unavailable */
public record SystemStatusResponse(boolean mlAvailable, boolean dbAvailable, String demoMode,
        List<ProviderStatus> providers, List<DataSourceStatus> dataSources) {

    public record ProviderStatus(String name, boolean healthy) {
    }

    public record DataSourceStatus(String source, Instant lastSuccessAt, Instant lastErrorAt, String lastError,
            Integer recordsLastRun) {
    }
}
