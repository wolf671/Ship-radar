package com.shipradar.risk.application;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.domain.VesselFeatures;
import java.util.List;

/** Collects what the scorers need to know. */
public interface FeatureBuilder {

    /**
     * @param origin the least real origin among the position and the signals used
     * @param remainingNm for people to read. Unlike the feature, it is also there for a vessel that waits off its port
     */
    record Candidate(VesselFeatures features, DataOrigin origin, Double remainingNm) {
    }

    /** Every vessel with a position in the last 10 minutes. */
    List<Candidate> candidates();
}
