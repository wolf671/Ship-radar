package com.shipradar.ingest.domain;

/** Anything an AIS provider can deliver. */
public sealed interface AisMessage permits PositionReport, VesselStatic {

    int mmsi();
}
