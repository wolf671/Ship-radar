package com.shipradar.risk.domain;

import java.time.Instant;

/**
 * What is known about one vessel at one moment. Null means unknown, never zero. {@code VesselFeatures} in
 * contracts/ml-api.yaml describes every field; the names are the same in snake_case.
 */
public record VesselFeatures(int mmsi, Instant ts, double lat, double lon, Double sog, Double cog, Integer navStatus,
        Integer shipType, Double lengthM, Double draughtM, String destLocode, Double remainingNm, Double sogMean6h,
        Double sogStd6h, Double sogDropRatio, Double congestionIdx, String congestionLocode, Integer vesselsWaiting,
        Double vesselsUsual, Double waveHeightM, Double windSpeedMs, Double chokepointIdx, String chokepointName,
        Double newsIdx, Double disasterIdx, Double reportedEtaHours, Double gapMinutes, Double impliedSpeedKn,
        Double sogMean3h, Double radiusNm3h, Double draughtChangeM, Step step) {

    /** The newest movement, input of the anomaly model in ml. */
    public record Step(double speedDeltaKn, double courseDeltaDeg, double gapMinutes, double distanceJumpNm) {
    }
}
