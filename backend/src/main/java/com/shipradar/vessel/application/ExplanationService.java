package com.shipradar.vessel.application;

import com.shipradar.language.api.LanguageProvider;
import com.shipradar.language.application.LanguageModel;
import com.shipradar.language.application.LanguageModel.Sentence;
import com.shipradar.risk.api.RiskScore;
import com.shipradar.risk.application.MlScorer.MlUnavailableException;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.vessel.api.Explanation;
import com.shipradar.vessel.api.VesselDetail;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** One sentence about the latest score. Those of an LLM cost money, so they are kept for a while. */
@Service
public class ExplanationService {

    private static final Logger log = LoggerFactory.getLogger(ExplanationService.class);
    private static final Duration KEEP = Duration.ofMinutes(15);

    private record Key(int mmsi, String modelVersion, RiskLevel level) {
    }

    private record Kept(Sentence sentence, Instant until) {
    }

    private final LanguageModel ml;
    private final InstantSource clock;
    private final Map<Key, Kept> cache = new ConcurrentHashMap<>();

    @Autowired
    ExplanationService(LanguageModel ml) {
        this(ml, InstantSource.system());
    }

    ExplanationService(LanguageModel ml, InstantSource clock) {
        this.ml = ml;
        this.clock = clock;
    }

    /** Empty when the vessel has no score. */
    public Optional<Explanation> explain(VesselDetail vessel) {
        RiskScore risk = vessel.summary().risk();
        if (risk == null) {
            return Optional.empty();
        }
        Sentence sentence = sentence(vessel, risk);
        return Optional.of(new Explanation(vessel.summary().mmsi(), sentence.explanation(), sentence.provider(),
                risk.modelVersion(), risk.dataOrigin()));
    }

    private Sentence sentence(VesselDetail vessel, RiskScore risk) {
        Key key = new Key(vessel.summary().mmsi(), risk.modelVersion(), risk.riskLevel());
        Instant now = clock.instant();
        cache.values().removeIf(kept -> !kept.until().isAfter(now));
        Kept kept = cache.get(key);
        if (kept != null) {
            return kept.sentence();
        }
        try {
            Sentence sentence = ml.explain(key.mmsi(), vessel.summary().name(), vessel.destination(), risk);
            // A template costs nothing, and after a failure the LLM gets another chance
            if (sentence.provider() == LanguageProvider.ANTHROPIC) {
                cache.put(key, new Kept(sentence, now.plus(KEEP)));
            }
            return sentence;
        } catch (MlUnavailableException e) {
            log.warn("No explanation from ml: {}", e.getMessage());
            return new Sentence(risk.topReason(), LanguageProvider.TEMPLATE);
        }
    }
}
