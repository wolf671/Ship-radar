package com.shipradar.report.api;

import com.shipradar.common.domain.DataOrigin;
import java.util.Map;

/** Live and other ships never share a record, because simulated ships do not measure the model. */
public record EtaAccuracy(int hoursBefore, int arrivals, double modelErrorHours, double modelBiasHours,
        double reportedErrorHours, int modelCloser, Map<String, Integer> originMix, DataOrigin dataOrigin,
        DataOrigin etaModelOrigin) {
}
