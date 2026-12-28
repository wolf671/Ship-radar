package com.shipradar.ingest.application;

import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Keeps 48 hours of positions. The database function keeps those of Open Waters AIS, which are far fewer, for 72. */
@Component
class PositionPurge {

    private static final Logger log = LoggerFactory.getLogger(PositionPurge.class);
    private static final int KEEP_HOURS = 48;

    private final IngestStore store;

    PositionPurge(IngestStore store) {
        this.store = store;
    }

    @Scheduled(initialDelay = 1, fixedDelay = 60, timeUnit = TimeUnit.MINUTES)
    void purge() {
        long deleted = store.purgePositions(KEEP_HOURS);
        if (deleted > 0) {
            log.info("Purged {} positions older than {} hours", deleted, KEEP_HOURS);
        }
    }
}
