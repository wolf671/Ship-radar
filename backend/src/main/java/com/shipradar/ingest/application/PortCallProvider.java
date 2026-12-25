package com.shipradar.ingest.application;

import com.shipradar.common.domain.DataOrigin;
import java.util.List;

/** A source of port calls. Digitraffic removes its v1 API after 2027-07-01, so only the adapter knows the format. */
public interface PortCallProvider {

    String name();

    DataOrigin origin();

    List<PortCall> fetch();
}
