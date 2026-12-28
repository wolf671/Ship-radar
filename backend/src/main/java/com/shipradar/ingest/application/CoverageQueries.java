package com.shipradar.ingest.application;

import com.shipradar.ingest.api.CoverageArea;
import java.util.List;

public interface CoverageQueries {

    /** Ships heard in the last 30 minutes, for the Baltic and every area that Open Waters AIS is asked for. */
    List<CoverageArea> areas();
}
