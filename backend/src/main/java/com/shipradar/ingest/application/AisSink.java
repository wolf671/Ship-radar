package com.shipradar.ingest.application;

import com.shipradar.ingest.domain.PositionReport;
import com.shipradar.ingest.domain.VesselStatic;

/** Where providers deliver their data. Never blocks: when ingest cannot keep up, messages are dropped and counted. */
public interface AisSink {

    void position(PositionReport report);

    void vessel(VesselStatic vessel);
}
