package com.shipradar.report.api;

import com.shipradar.common.domain.DataOrigin;
import java.time.LocalDate;

public record ScoreDay(LocalDate day, String locode, String name, double avgRisk, int highCount, DataOrigin dataOrigin) {
}
