package com.shipradar.risk.domain;

import com.shipradar.common.domain.DataOrigin;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** @param dataOrigin the least real origin in the training data */
public record TrainedModel(String version, String kind, Instant trainedAt, DataOrigin dataOrigin,
        Map<String, Object> metrics, List<String> featureList, String notes) {
}
