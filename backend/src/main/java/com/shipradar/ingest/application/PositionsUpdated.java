package com.shipradar.ingest.application;

import java.util.Set;

/** Published after new positions are committed. */
public record PositionsUpdated(Set<Integer> mmsis) {
}
