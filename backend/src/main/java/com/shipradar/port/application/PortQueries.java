package com.shipradar.port.application;

import com.shipradar.port.api.Chokepoint;
import com.shipradar.port.api.CongestionDay;
import com.shipradar.port.api.Port;
import com.shipradar.port.api.WaitingVessel;
import java.util.List;
import java.util.Optional;

public interface PortQueries {

    List<Port> ports();

    Optional<Port> port(String locode);

    /** Vessels below 0.5 knots inside an anchorage of the port. */
    List<WaitingVessel> waitingVessels(String locode);

    /** Oldest first. @param days today included */
    List<CongestionDay> congestion(String locode, int days);

    List<Chokepoint> chokepoints();
}
