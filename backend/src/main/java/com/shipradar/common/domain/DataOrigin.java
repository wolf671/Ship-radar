package com.shipradar.common.domain;

/** Where a record came from. See the data_origin rules in docs/ARCHITECTURE.md. */
public enum DataOrigin {
    LIVE_DIGITRAFFIC, LIVE_OTHER, REPLAY, SIMULATED, SYNTHETIC, PAID_TRIAL
}
