package com.shipradar.signal.application;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.signal.domain.SignalEvent;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

/**
 * The result of one run.
 *
 * @param complete whether these are all current events of the source. Its other events then end now
 */
public record SignalBatch(List<SignalEvent> events, List<PortDay> portDays, boolean complete) {

    /** @param vesselsWaiting null when the source does not know, as with {@code portwatchCalls} */
    public record PortDay(String locode, LocalDate day, Integer vesselsWaiting, Integer portwatchCalls,
            DataOrigin origin) {
    }

    SignalBatch shifted(Duration by) {
        return new SignalBatch(events.stream().map(e -> e.shifted(by)).toList(), portDays, complete);
    }
}
