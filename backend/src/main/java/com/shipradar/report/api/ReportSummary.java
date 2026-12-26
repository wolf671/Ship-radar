package com.shipradar.report.api;

import com.shipradar.common.domain.DataOrigin;
import java.util.Map;

public record ReportSummary(int shipsTracked, int shipsHigh, int shipsWithoutPort, int shipsWithDelay,
        Double avgDelayHours, Map<String, Integer> originMix, DataOrigin etaModelOrigin) {
}
