package com.shipradar.ingest.application;

import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Starts the providers named in AIS_PROVIDER, and stores their errors in data_source_status. */
@Component
public class ProviderRunner {

    private static final Logger log = LoggerFactory.getLogger(ProviderRunner.class);

    private final List<AisProvider> active;
    private final IngestService ingest;
    private final IngestStore store;
    private final Map<String, Instant> recordedErrors = new HashMap<>();

    ProviderRunner(List<AisProvider> providers, IngestProperties properties, IngestService ingest, IngestStore store) {
        this.active = providers.stream().filter(p -> properties.providers().contains(p.name())).toList();
        this.ingest = ingest;
        this.store = store;
    }

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        for (AisProvider provider : active) {
            log.info("Starting AIS provider {}", provider.name());
            provider.start(ingest.sinkFor(provider.name()));
        }
    }

    @PreDestroy
    void stop() {
        active.forEach(AisProvider::stop);
    }

    /** Active providers by name, in the order they start. */
    public Map<String, ProviderHealth> health() {
        Map<String, ProviderHealth> health = new LinkedHashMap<>();
        active.forEach(provider -> health.put(provider.name(), provider.health()));
        return health;
    }

    @Scheduled(fixedDelay = 5, timeUnit = TimeUnit.SECONDS)
    void recordErrors() {
        for (AisProvider provider : active) {
            ProviderHealth health = provider.health();
            Instant at = health.lastErrorAt();
            if (at != null && !at.equals(recordedErrors.get(provider.name()))) {
                store.recordError(provider.name(), health.lastError(), at);
                recordedErrors.put(provider.name(), at);
            }
        }
    }
}
