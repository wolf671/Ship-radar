package com.shipradar.ingest.application;

import com.shipradar.audit.application.Actor;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClientException;

/** Fetches port calls. Runs only together with Digitraffic, so that the simulator needs no network. */
@Service
class PortCallService {

    private static final Logger log = LoggerFactory.getLogger(PortCallService.class);

    private final PortCallProvider provider;
    private final IngestStore store;
    private final TransactionTemplate transaction;
    private final boolean enabled;

    PortCallService(PortCallProvider provider, IngestStore store, TransactionTemplate transaction,
            IngestProperties properties) {
        this.provider = provider;
        this.store = store;
        this.transaction = transaction;
        this.enabled = properties.providers().contains(IngestProperties.DIGITRAFFIC);
    }

    @Scheduled(initialDelay = 5, fixedDelay = 15 * 60, timeUnit = TimeUnit.SECONDS)
    void refresh() {
        if (!enabled) {
            return;
        }
        List<PortCall> calls;
        try {
            calls = provider.fetch();
        } catch (RestClientException e) {
            log.warn("Port calls failed: {}", e.getMessage());
            store.recordError(provider.name(), e.getMessage(), Instant.now());
            return;
        }
        Actor.runAs(IngestService.ACTOR, () -> transaction.executeWithoutResult(status -> {
            int changed = store.savePortCalls(provider.name(), provider.origin(), calls);
            store.recordSuccess(provider.name(), calls.size());
            log.info("Port calls: {} received, {} new or changed", calls.size(), changed);
        }));
    }
}
