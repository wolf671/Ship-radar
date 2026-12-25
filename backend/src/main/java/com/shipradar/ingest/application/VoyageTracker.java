package com.shipradar.ingest.application;

import com.shipradar.ingest.domain.DestinationMatcher;
import com.shipradar.ingest.domain.VoyageState;
import com.shipradar.vessel.domain.VoyageStatus;
import java.util.Collection;
import org.springframework.stereotype.Component;

/** Opens and closes voyages as destinations and positions change. Runs inside the transaction of the batch. */
@Component
class VoyageTracker {

    private final IngestStore store;
    private final DestinationMatcher destinations;
    private final double radiusKm;

    VoyageTracker(IngestStore store, DestinationMatcher destinations, IngestProperties properties) {
        this.store = store;
        this.destinations = destinations;
        this.radiusKm = properties.arrivalRadiusKm();
    }

    void update(Collection<Integer> mmsis) {
        if (mmsis.isEmpty()) {
            return;
        }
        for (VoyageState state : store.voyageStates(mmsis)) {
            String locode = destinations.match(state.destination());
            boolean inPort = locode != null && state.ts() != null
                    && store.inPort(locode, state.lat(), state.lon(), radiusKm);
            switch (state.next(locode, inPort)) {
                case NONE -> { }
                case OPEN -> store.openVoyage(state, locode);
                case ABANDON -> store.closeVoyage(state.latest().id(), VoyageStatus.UNKNOWN, null);
                case ABANDON_AND_OPEN -> {
                    store.closeVoyage(state.latest().id(), VoyageStatus.UNKNOWN, null);
                    store.openVoyage(state, locode);
                }
                case ARRIVE -> store.closeVoyage(state.latest().id(), VoyageStatus.ARRIVED, state.ts());
                case UPDATE_ETA -> store.updateVoyageEta(state.latest().id(), state.reportedEta());
            }
        }
    }
}
