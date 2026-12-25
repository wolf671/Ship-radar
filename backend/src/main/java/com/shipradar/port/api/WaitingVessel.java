package com.shipradar.port.api;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.vessel.api.Position;

public record WaitingVessel(int mmsi, String name, Integer shipType, Position position, RiskLevel riskLevel,
        DataOrigin dataOrigin) {
}
