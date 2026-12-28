package com.shipradar.ingest.domain;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.vessel.domain.VoyageStatus;
import java.time.Instant;
import java.util.UUID;

/** What is known about a vessel when its voyage is updated. {@code ts} is null before its first position. */
public record VoyageState(int mmsi, String destination, Instant reportedEta, DataOrigin origin, Instant ts, Double lat,
        Double lon, Double sog, Voyage latest) {

    /** The newest voyage of the vessel. Its arrival is on the clock of the ETA, which is simulated for a simulated vessel. */
    public record Voyage(UUID id, String destLocode, VoyageStatus status, Instant reportedEta, Instant actualArrival) {
    }

    public enum Action {
        NONE, OPEN, ABANDON, ABANDON_AND_OPEN, ARRIVE, UPDATE_ETA
    }

    private static final double STOPPED_BELOW_KNOTS = 0.5;

    /**
     * @param locode matched destination, or null when the text matches no known port
     * @param inPort whether the vessel is inside the port radius or an anchorage of that port
     */
    public Action next(String locode, boolean inPort) {
        boolean underway = latest != null && latest.status() == VoyageStatus.UNDERWAY;
        if (locode == null) {
            return underway ? Action.ABANDON : Action.NONE;
        }
        boolean lyingInPort = inPort && sog != null && sog < STOPPED_BELOW_KNOTS;
        if (latest == null || latest.status() == VoyageStatus.UNKNOWN || !locode.equals(latest.destLocode())) {
            // Already there when first seen: the arrival time is unknown, so there is no voyage to record
            if (ts == null || lyingInPort) {
                return underway ? Action.ABANDON : Action.NONE;
            }
            return underway ? Action.ABANDON_AND_OPEN : Action.OPEN;
        }
        if (underway) {
            if (lyingInPort) {
                return Action.ARRIVE;
            }
            return reportedEta == null || reportedEta.equals(latest.reportedEta()) ? Action.NONE : Action.UPDATE_ETA;
        }
        // Arrived earlier. Crews often sail on without changing the text, so only a newer ETA proves a new trip.
        boolean newTrip = !inPort && reportedEta != null && !reportedEta.equals(latest.reportedEta())
                && latest.actualArrival() != null && reportedEta.isAfter(latest.actualArrival());
        return newTrip ? Action.OPEN : Action.NONE;
    }
}
