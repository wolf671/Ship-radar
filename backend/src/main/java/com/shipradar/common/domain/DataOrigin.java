package com.shipradar.common.domain;

/** Where a record came from, from most to least real. See the data_origin rules in docs/ARCHITECTURE.md. */
public enum DataOrigin {
    LIVE_DIGITRAFFIC, LIVE_OTHER, PAID_TRIAL, REPLAY, SIMULATED, SYNTHETIC
}
