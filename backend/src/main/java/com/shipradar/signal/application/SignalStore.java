package com.shipradar.signal.application;

import com.shipradar.common.domain.DataOrigin;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface SignalStore {

    /** A port or chokepoint. @param portwatchId its id at IMF PortWatch */
    record Place(String id, String name, String portwatchId) {
    }

    /** A 1-degree cell. @param locode a port in it, or null. The position is then that of the port */
    record Cell(double lat, double lon, String locode) {
    }

    /** @param usual 90th percentile of the last 7 days, today excluded. Null without history */
    record Waiting(String locode, String portName, int vessels, Double usual, DataOrigin origin) {
    }

    List<Place> ports();

    List<Place> chokepoints();

    /** Cells with a port come first, then those with the most vessels. */
    List<Cell> cells(int limit);

    /** Ports with an anchorage and at least one vessel within 50 km in the last 24 hours. */
    List<Waiting> waiting();

    void save(String source, SignalBatch batch, Instant now);

    /** The last successful run, or empty when what it stored came from a fixture. */
    Optional<Instant> lastLiveSuccess(String source);
}
