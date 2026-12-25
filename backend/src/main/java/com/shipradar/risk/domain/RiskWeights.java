package com.shipradar.risk.domain;

import java.util.stream.DoubleStream;

/** How much each component counts. Design choices, not validated: see docs/RISK_MODEL.md. */
public record RiskWeights(double congestion, double weather, double chokepoint, double speedDrop, double news,
        double disaster, double predictedDelay) {

    public static final RiskWeights DEFAULT = new RiskWeights(0.2125, 0.17, 0.17, 0.1275, 0.085, 0.085, 0.15);

    public RiskWeights {
        double[] all = {congestion, weather, chokepoint, speedDrop, news, disaster, predictedDelay};
        // Written so that NaN fails too
        if (!DoubleStream.of(all).allMatch(w -> w >= 0 && w <= 1) || Math.abs(DoubleStream.of(all).sum() - 1) > 0.001) {
            throw new IllegalArgumentException("Weights must be between 0 and 1 and add up to 1");
        }
    }
}
