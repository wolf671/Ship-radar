package com.shipradar.risk.application;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.application.FeatureBuilder.Candidate;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Records the ETA model in use, and collects real voyages to train the next one on. */
@Component
class EtaModelJobs {

    private static final Logger log = LoggerFactory.getLogger(EtaModelJobs.class);
    private static final int MOORED = 5;

    private final MlScorer ml;
    private final ModelRegistry registry;
    private final FeatureBuilder features;
    private final TrainingSamples samples;
    private final boolean enabled;

    EtaModelJobs(MlScorer ml, ModelRegistry registry, FeatureBuilder features, TrainingSamples samples,
            RiskProperties properties) {
        this.ml = ml;
        this.registry = registry;
        this.features = features;
        this.samples = samples;
        this.enabled = properties.enabled();
    }

    @Scheduled(initialDelay = 20, fixedDelay = 300, timeUnit = TimeUnit.SECONDS)
    void recordModel() {
        if (enabled) {
            guarded(() -> ml.etaModel().ifPresent(registry::add));
        }
    }

    @Scheduled(initialDelay = 5, fixedRate = 60, timeUnit = TimeUnit.MINUTES)
    void collectSamples() {
        if (enabled) {
            guarded(this::collect);
        }
    }

    /** Only live vessels: whatever the simulator or a replay does teaches nothing about real arrivals. */
    void collect() {
        List<Candidate> live = features.candidates().stream()
                .filter(c -> c.origin() == DataOrigin.LIVE_DIGITRAFFIC && c.features().remainingNm() != null
                        && !Integer.valueOf(MOORED).equals(c.features().navStatus()))
                .toList();
        if (!live.isEmpty()) {
            samples.save(live);
            log.info("Kept the features of {} live vessels for training", live.size());
        }
    }

    private static void guarded(Runnable work) {
        try {
            work.run();
        } catch (DataAccessException e) {
            log.warn("Database problem: {}", e.getMessage());
        }
    }
}
