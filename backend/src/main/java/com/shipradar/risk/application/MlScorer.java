package com.shipradar.risk.application;

import com.shipradar.risk.domain.RiskWeights;
import com.shipradar.risk.domain.Score;
import com.shipradar.risk.domain.TrainedModel;
import com.shipradar.risk.domain.VesselFeatures;
import java.util.List;
import java.util.Optional;

public interface MlScorer {

    int MAX_BATCH = 1000;

    /** ml did not give a usable answer. */
    class MlUnavailableException extends RuntimeException {

        private final boolean temporary;

        /** @param temporary whether trying again at once may help */
        public MlUnavailableException(String message, boolean temporary) {
            super(message);
            this.temporary = temporary;
        }

        public boolean temporary() {
            return temporary;
        }
    }

    /**
     * @param vessels at most {@link #MAX_BATCH}
     * @return one score per vessel, in the same order
     */
    List<Score> score(List<VesselFeatures> vessels, RiskWeights weights) throws MlUnavailableException;

    /** The ETA model that ml uses now. Empty without one, and when ml does not answer. */
    Optional<TrainedModel> etaModel();
}
