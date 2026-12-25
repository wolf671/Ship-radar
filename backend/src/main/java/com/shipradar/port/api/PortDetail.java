package com.shipradar.port.api;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.util.List;

public record PortDetail(@JsonUnwrapped Port port, List<WaitingVessel> waitingVessels) {
}
