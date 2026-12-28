package com.shipradar.vessel.application;

/** Data about one ship that is only worth a request when somebody looks at it. */
public interface VesselParticulars {

    /** Asks at most once in 24 hours, and never fails. @return whether new data was stored */
    boolean refresh(int mmsi);
}
