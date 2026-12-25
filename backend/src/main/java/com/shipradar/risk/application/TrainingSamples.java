package com.shipradar.risk.application;

import com.shipradar.risk.application.FeatureBuilder.Candidate;
import java.util.List;

public interface TrainingSamples {

    /** With the agent's ETA as it is now, because later it would tell about the future. */
    void save(List<Candidate> candidates);
}
