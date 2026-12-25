package com.shipradar.risk.domain;

public enum RiskLevel {
    LOW, MEDIUM, HIGH;

    public static RiskLevel of(double score) {
        return score >= 70 ? HIGH : score >= 40 ? MEDIUM : LOW;
    }
}
