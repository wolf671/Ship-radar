package com.shipradar.system.application;

public interface MlHealthPort {

    /** Never throws: any failure to reach ml means it is not available. */
    boolean isAvailable();
}
