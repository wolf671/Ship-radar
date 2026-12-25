package com.shipradar.port.api;

import com.shipradar.common.domain.DataOrigin;
import java.time.LocalDate;

public record CongestionDay(LocalDate day, Integer vesselsWaiting, Double medianWaitHours, Integer portwatchCalls,
        String source, DataOrigin dataOrigin) {
}
