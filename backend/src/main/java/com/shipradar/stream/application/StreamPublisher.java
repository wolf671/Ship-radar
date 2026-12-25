package com.shipradar.stream.application;

import com.shipradar.ingest.application.PositionsUpdated;
import com.shipradar.stream.api.VesselUpdate;
import com.shipradar.stream.application.StreamQueries.NewScore;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Collects what changed and sends it to the open streams every 2 seconds. */
@Component
class StreamPublisher {

    private final StreamHub hub;
    private final StreamQueries queries;
    private final JsonMapper json;
    private final Set<Integer> changed = ConcurrentHashMap.newKeySet();
    private Long lastScoreId;

    StreamPublisher(StreamHub hub, StreamQueries queries, JsonMapper json) {
        this.hub = hub;
        this.queries = queries;
        this.json = json;
    }

    @EventListener
    void onPositions(PositionsUpdated event) {
        changed.addAll(event.mmsis());
    }

    @Scheduled(fixedDelay = 2, timeUnit = TimeUnit.SECONDS)
    synchronized void publish() {
        if (!hub.hasClients()) {
            // Clients load a snapshot when they connect, so nothing before that matters
            changed.clear();
            lastScoreId = null;
            return;
        }
        if (lastScoreId == null) {
            lastScoreId = queries.newestScoreId();
        }
        // ponytail: ids can commit out of order with several writers. Then compare scored_at per vessel instead
        List<NewScore> scores = queries.scoresAfter(lastScoreId);
        scores.forEach(score -> changed.add(score.alert().mmsi()));

        List<Integer> batch = List.copyOf(changed);
        batch.forEach(changed::remove);
        List<VesselUpdate> updates;
        try {
            updates = batch.isEmpty() ? List.of() : queries.latest(batch);
        } catch (RuntimeException e) {
            changed.addAll(batch);
            throw e;
        }
        if (!updates.isEmpty()) {
            hub.broadcast("positions", json.writeValueAsString(updates));
        }
        for (NewScore score : scores) {
            if (score.turnedHigh()) {
                hub.broadcast("alert", json.writeValueAsString(score.alert()));
            }
            lastScoreId = score.alert().id();
        }
    }

    @Scheduled(fixedRate = 15, timeUnit = TimeUnit.SECONDS)
    void heartbeat() {
        hub.broadcast("heartbeat", "{}");
    }
}
