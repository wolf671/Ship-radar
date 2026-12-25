package com.shipradar.ingest.infrastructure;

import com.shipradar.ingest.application.AisProvider;
import com.shipradar.ingest.application.AisSink;
import com.shipradar.ingest.application.IngestProperties;
import com.shipradar.ingest.application.ProviderHealth;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Placeholder for a commercial provider. It never contacts Datalastic: its API and terms must be checked with a real key
 * first. Its records must use {@code DataOrigin.PAID_TRIAL}.
 */
@Component
class DatalasticProvider implements AisProvider {

    private static final Logger log = LoggerFactory.getLogger(DatalasticProvider.class);

    private final boolean hasKey;
    private volatile ProviderHealth health = new ProviderHealth(false, null, null);

    DatalasticProvider(IngestProperties properties) {
        String key = properties.datalastic().apiKey();
        this.hasKey = key != null && !key.isBlank();
    }

    @Override
    public String name() {
        return IngestProperties.DATALASTIC;
    }

    @Override
    public void start(AisSink sink) {
        String reason = hasKey ? "Not implemented yet" : "Disabled: DATALASTIC_API_KEY is not set";
        log.warn("Datalastic: {}", reason);
        health = new ProviderHealth(false, reason, Instant.now());
    }

    @Override
    public void stop() {
        // Nothing is running
    }

    @Override
    public ProviderHealth health() {
        return health;
    }
}
