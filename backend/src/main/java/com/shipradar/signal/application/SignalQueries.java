package com.shipradar.signal.application;

import com.shipradar.common.api.PageResponse;
import com.shipradar.signal.api.Signal;
import com.shipradar.signal.domain.SignalType;
import java.time.Instant;

public interface SignalQueries {

    /**
     * Newest first, or most severe first with {@code active}.
     *
     * @param type null for all
     * @param since null for the last 7 days
     * @param active only signals that are valid now, whenever they started
     */
    PageResponse<Signal> list(SignalType type, Instant since, boolean active, int limit, int offset);
}
