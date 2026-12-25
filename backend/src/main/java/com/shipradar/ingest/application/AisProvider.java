package com.shipradar.ingest.application;

/** A source of vessel data. Implementations run on their own threads and only convert to our records. */
public interface AisProvider {

    /** The name used in AIS_PROVIDER and in data_source_status. */
    String name();

    void start(AisSink sink);

    void stop();

    ProviderHealth health();
}
