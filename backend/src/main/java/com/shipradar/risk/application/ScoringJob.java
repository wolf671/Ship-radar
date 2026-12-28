package com.shipradar.risk.application;

import com.shipradar.ingest.application.DemoTimeline;
import com.shipradar.risk.application.FeatureBuilder.Candidate;
import com.shipradar.risk.application.MlScorer.MlUnavailableException;
import com.shipradar.risk.application.RiskStore.OriginatedScore;
import com.shipradar.risk.domain.JavaRuleScorer;
import com.shipradar.risk.domain.RiskWeights;
import com.shipradar.risk.domain.Score;
import com.shipradar.risk.domain.VesselFeatures;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;

/** Scores every active vessel once a minute: with ml, or with the local rules when ml is down. */
@Component
class ScoringJob {

    private static final Logger log = LoggerFactory.getLogger(ScoringJob.class);
    /** The longest period that the API can ask for. */
    private static final Duration KEEP = Duration.ofDays(7);

    private final FeatureBuilder features;
    private final MlScorer ml;
    private final RiskStore store;
    private final boolean enabled;

    ScoringJob(FeatureBuilder features, MlScorer ml, RiskStore store, RiskProperties properties) {
        this.features = features;
        this.ml = ml;
        this.store = store;
        this.enabled = properties.enabled();
    }

    // The first positions and signals arrive within 20 seconds after the start
    @Scheduled(initialDelay = 25, fixedRate = 60, timeUnit = TimeUnit.SECONDS)
    void scheduled() {
        if (!enabled) {
            return;
        }
        try {
            run();
        } catch (DataAccessException | TransactionException e) {
            log.warn("No scores this time, database problem: {}", e.getMessage());
        }
    }

    @EventListener(DemoTimeline.Reached.class)
    @Order(2)
    void onDemo() {
        scheduled();
    }

    synchronized void run() {
        List<Candidate> candidates = features.candidates();
        if (candidates.isEmpty()) {
            return;
        }
        RiskWeights weights = store.weights();
        List<OriginatedScore> scores = new ArrayList<>();
        for (int from = 0; from < candidates.size(); from += MlScorer.MAX_BATCH) {
            List<Candidate> part = candidates.subList(from, Math.min(from + MlScorer.MAX_BATCH, candidates.size()));
            List<Score> results = score(part.stream().map(Candidate::features).toList(), weights);
            for (int i = 0; i < part.size(); i++) {
                scores.add(new OriginatedScore(results.get(i), part.get(i).origin(), part.get(i).remainingNm()));
            }
        }
        store.save(scores, Instant.now());
        log.info("Scored {} vessels with {}", scores.size(), scores.getLast().score().scorer());
    }

    private List<Score> score(List<VesselFeatures> vessels, RiskWeights weights) {
        try {
            return ml.score(vessels, weights);
        } catch (MlUnavailableException e) {
            log.warn("Using the local rules: {}", e.getMessage());
            return vessels.stream().map(v -> JavaRuleScorer.score(v, weights)).toList();
        }
    }

    @Scheduled(initialDelay = 2, fixedDelay = 60, timeUnit = TimeUnit.MINUTES)
    void purge() {
        int deleted = store.deleteOlderThan(KEEP);
        if (deleted > 0) {
            log.info("Deleted {} scores older than {} days", deleted, KEEP.toDays());
        }
    }
}
