package com.shipradar.ingest.application;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.ingest.domain.PositionReport;
import com.shipradar.ingest.domain.VesselStatic;
import com.shipradar.ingest.domain.VoyageState;
import com.shipradar.vessel.domain.VoyageStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface IngestStore {

    /** Skips positions that are already stored and returns the ones that were new. */
    List<PositionReport> savePositions(List<PositionReport> positions);

    void saveVessels(Collection<VesselStatic> vessels);

    List<VoyageState> voyageStates(Collection<Integer> mmsis);

    boolean inPort(String locode, double lat, double lon, double radiusKm);

    void openVoyage(VoyageState state, String destLocode);

    void closeVoyage(UUID id, VoyageStatus status, Instant arrival);

    void updateVoyageEta(UUID id, Instant eta);

    int savePortCalls(String source, DataOrigin origin, List<PortCall> calls);

    void recordSuccess(String source, int records);

    void recordError(String source, String error, Instant at);

    long purgePositions(int hours);
}
