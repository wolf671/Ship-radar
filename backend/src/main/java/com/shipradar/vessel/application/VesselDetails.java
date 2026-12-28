package com.shipradar.vessel.application;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.vessel.api.VesselDetail;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class VesselDetails {

    private final VesselQueries vessels;
    private final VesselParticulars particulars;

    VesselDetails(VesselQueries vessels, VesselParticulars particulars) {
        this.vessels = vessels;
        this.particulars = particulars;
    }

    /** What we know about the ship. For one from Open Waters AIS, that service is asked first. */
    public Optional<VesselDetail> open(int mmsi) {
        Optional<VesselDetail> detail = vessels.detail(mmsi);
        boolean changed = detail.isPresent() && detail.get().summary().dataOrigin() == DataOrigin.LIVE_OTHER
                && particulars.refresh(mmsi);
        return changed ? vessels.detail(mmsi) : detail;
    }
}
