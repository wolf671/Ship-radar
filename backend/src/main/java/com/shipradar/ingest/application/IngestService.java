package com.shipradar.ingest.application;

import com.shipradar.audit.application.Actor;
import com.shipradar.ingest.domain.AisMessage;
import com.shipradar.ingest.domain.AisNormalizer;
import com.shipradar.ingest.domain.PositionReport;
import com.shipradar.ingest.domain.VesselStatic;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

/** Collects messages from all providers and writes them in batches. */
@Service
public class IngestService {

    static final String ACTOR = "ingest";

    private static final Logger log = LoggerFactory.getLogger(IngestService.class);
    private static final int MAX_BATCH = 5_000;

    private record Item(String source, AisMessage message) {
    }

    private record PositionKey(int mmsi, Instant ts) {
    }

    private final BlockingQueue<Item> queue;
    private final AtomicLong dropped = new AtomicLong();
    private final IngestStore store;
    private final VoyageTracker voyages;
    private final TransactionTemplate transaction;
    private final ApplicationEventPublisher events;

    IngestService(IngestStore store, VoyageTracker voyages, TransactionTemplate transaction,
            ApplicationEventPublisher events, IngestProperties properties) {
        this.store = store;
        this.voyages = voyages;
        this.transaction = transaction;
        this.events = events;
        this.queue = new ArrayBlockingQueue<>(properties.queueCapacity());
    }

    /** @param source provider name, for data_source_status */
    AisSink sinkFor(String source) {
        return new AisSink() {
            @Override
            public void position(PositionReport report) {
                offer(new Item(source, report));
            }

            @Override
            public void vessel(VesselStatic vessel) {
                offer(new Item(source, vessel));
            }
        };
    }

    private void offer(Item item) {
        if (!queue.offer(item)) {
            dropped.incrementAndGet();
        }
    }

    /** For a user who waits for it. Everything else goes through the queue. */
    public void saveNow(VesselStatic vessel) {
        AisNormalizer.vessel(vessel).ifPresent(v -> Actor.runAs(ACTOR, () -> transaction.executeWithoutResult(status -> {
            store.saveVessels(List.of(v));
            voyages.update(Set.of(v.mmsi()));
        })));
    }

    @Scheduled(fixedDelay = 2, timeUnit = TimeUnit.SECONDS)
    void flush() {
        long lost = dropped.getAndSet(0);
        if (lost > 0) {
            log.warn("Ingest cannot keep up: dropped {} messages", lost);
        }
        List<Item> batch = new ArrayList<>();
        queue.drainTo(batch, MAX_BATCH);
        if (batch.isEmpty()) {
            return;
        }
        try {
            Actor.runAs(ACTOR, () -> save(batch));
        } catch (DataAccessResourceFailureException | TransientDataAccessException | TransactionException e) {
            log.warn("Database unavailable, keeping {} messages for the next try: {}", batch.size(), e.getMessage());
            batch.forEach(this::offer);
        } catch (DataAccessException e) {
            // Trying the same rows again would fail again and block everything behind them
            log.error("Dropped a batch of {} messages", batch.size(), e);
        }
    }

    private void save(List<Item> batch) {
        Instant now = Instant.now();
        // Later messages replace earlier ones with the same key
        Map<PositionKey, PositionReport> positions = new LinkedHashMap<>();
        Map<Integer, VesselStatic> vessels = new LinkedHashMap<>();
        Map<String, Integer> usable = new HashMap<>();
        for (Item item : batch) {
            boolean valid = switch (item.message()) {
                case PositionReport report -> AisNormalizer.position(report, now)
                        .map(p -> positions.put(new PositionKey(p.mmsi(), p.ts()), p) == null).isPresent();
                case VesselStatic vessel -> AisNormalizer.vessel(vessel)
                        .map(v -> vessels.put(v.mmsi(), v) == null).isPresent();
            };
            usable.merge(item.source(), valid ? 1 : 0, Integer::sum);
        }

        List<PositionReport> stored = transaction.execute(status -> {
            store.saveVessels(vessels.values());
            List<PositionReport> added = store.savePositions(List.copyOf(positions.values()));
            Set<Integer> touched = new HashSet<>(vessels.keySet());
            added.forEach(position -> touched.add(position.mmsi()));
            voyages.update(touched);
            usable.forEach((source, count) -> {
                if (count > 0) {
                    store.recordSuccess(source, count);
                }
            });
            return added;
        });
        if (!stored.isEmpty()) {
            events.publishEvent(new PositionsUpdated(
                    stored.stream().map(PositionReport::mmsi).collect(Collectors.toUnmodifiableSet())));
        }
    }
}
