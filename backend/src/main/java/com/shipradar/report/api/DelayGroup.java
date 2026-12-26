package com.shipradar.report.api;

import com.shipradar.common.domain.DataOrigin;
import java.util.Map;

public record DelayGroup(Kind kind, String name, int n, double avgDelayHours, double p90DelayHours,
        Map<String, Integer> originMix, DataOrigin dataOrigin, DataOrigin etaModelOrigin) {

    public enum Kind {
        ROUTE, CHOKEPOINT
    }
}
