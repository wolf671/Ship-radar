package com.shipradar.report.api;

import com.shipradar.common.domain.DataOrigin;
import java.util.Map;

/** The ships on their way to one port. {@code dataOrigin} is null for a port without ships and without a count. */
public record PortRisk(String locode, String name, String country, int shipsTotal, int shipsHigh, int shipsMedium,
        Double avgDelayHours, Integer waitingNow, Map<String, Integer> originMix, DataOrigin dataOrigin,
        DataOrigin etaModelOrigin) {
}
