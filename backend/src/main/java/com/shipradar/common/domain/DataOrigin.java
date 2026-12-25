package com.shipradar.common.domain;

import java.util.Collection;
import java.util.Collections;

/** Where a record came from, from most to least real. See the data_origin rules in docs/ARCHITECTURE.md. */
public enum DataOrigin {
    LIVE_DIGITRAFFIC, LIVE_OTHER, PAID_TRIAL, REPLAY, SIMULATED, SYNTHETIC;

    /** The origin of a record made from several others. */
    public static DataOrigin leastReal(Collection<DataOrigin> origins) {
        return Collections.max(origins);
    }
}
