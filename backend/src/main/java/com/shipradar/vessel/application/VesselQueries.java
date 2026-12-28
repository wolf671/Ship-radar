package com.shipradar.vessel.application;

import com.shipradar.common.api.PageResponse;
import com.shipradar.risk.api.RiskScore;
import com.shipradar.vessel.api.MapVessel;
import com.shipradar.vessel.api.Position;
import com.shipradar.vessel.api.VesselDetail;
import com.shipradar.vessel.api.VesselSummary;
import java.util.List;
import java.util.Optional;

public interface VesselQueries {

    /** Vessels seen in the last 24 hours, highest risk first. */
    PageResponse<VesselSummary> list(VesselFilter filter, int limit, int offset);

    /** Vessels in the area that were seen in the last 24 hours, highest risk first. @param bbox null for all */
    List<MapVessel> map(List<Double> bbox);

    /** Scored vessels, highest risk first. @param locode only vessels on a voyage to this port, null for all */
    List<VesselSummary> topRisk(int limit, String locode);

    Optional<VesselDetail> detail(int mmsi);

    boolean exists(int mmsi);

    /** Oldest first, the last position of every minute. */
    List<Position> track(int mmsi, int hours);

    /** Oldest first, at most the newest 2000. */
    List<RiskScore> scores(int mmsi, int hours);
}
