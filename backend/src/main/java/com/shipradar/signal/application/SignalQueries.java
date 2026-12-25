package com.shipradar.signal.application;

import com.shipradar.common.api.PageResponse;
import com.shipradar.signal.api.Signal;
import com.shipradar.signal.domain.SignalType;
import java.time.Instant;

public interface SignalQueries {

    /** Newest first. @param type null for all, @param since null for the last 7 days */
    PageResponse<Signal> list(SignalType type, Instant since, int limit, int offset);
}
