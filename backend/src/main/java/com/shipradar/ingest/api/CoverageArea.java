package com.shipradar.ingest.api;

import java.time.Instant;
import java.util.List;

/**
 * @param bbox minLon, minLat, maxLon, maxLat
 * @param ships live ships, without the simulated ones
 * @param lastUpdate the latest live position, null when there was none in 24 hours
 */
public record CoverageArea(String id, String name, List<Double> bbox, int ships, int simulatedShips,
        List<CoverageSource> sources, Instant lastUpdate) {
}
