package com.shipradar.report.application;

import com.shipradar.report.api.DelayGroup;
import com.shipradar.report.api.EtaAccuracy;
import com.shipradar.report.api.LateShip;
import com.shipradar.report.api.PortRisk;
import com.shipradar.report.api.ReportSummary;
import com.shipradar.report.api.ScoreDay;
import java.util.List;
import java.util.Optional;

public interface ReportQueries {

    ReportSummary summary();

    /** Every port, most ships at risk first. */
    List<PortRisk> portsAtRisk();

    /** Ships on their way to the port with a predicted delay, the longest first. */
    List<LateShip> lateShips(String locode);

    List<DelayGroup> delayByRoute();

    /** Predicted against actual arrivals of the last 7 days: live ships first, then the longest time before arrival. */
    List<EtaAccuracy> etaAccuracy();

    /** @param locode null for all ports */
    List<ScoreDay> scoreHistory(String locode, int days);

    /** The whole view as text. Empty when it is not one of the views in the schema reporting. */
    Optional<String> csv(String view);

    /** Adds the current scores to the daily summary, which stays when the scores are deleted. */
    void recordScores();
}
