package com.shipradar.ingest.api;

import com.shipradar.common.domain.DataOrigin;

/** @param source digitraffic, or who heard the ships for Open Waters AIS */
public record CoverageSource(String source, int ships, DataOrigin dataOrigin) {
}
