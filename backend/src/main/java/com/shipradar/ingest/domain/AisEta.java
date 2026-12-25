package com.shipradar.ingest.domain;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** Decodes the packed ETA of AIS message 5: month, day, hour and minute in UTC, without a year. */
public final class AisEta {

    private AisEta() {
    }

    /**
     * Returns null when the ETA is not available. The year is the one that puts the ETA nearest to the message time:
     * crews often leave an old ETA in place, and "next occurrence" would move those a year ahead.
     */
    public static Instant decode(int eta, Instant messageTime) {
        int minute = eta & 0x3F;
        int hour = (eta >> 6) & 0x1F;
        int day = (eta >> 11) & 0x1F;
        int month = (eta >> 16) & 0x0F;
        if (month == 0 || day == 0 || hour >= 24 || minute >= 60) {
            return null;
        }
        int year = messageTime.atZone(ZoneOffset.UTC).getYear();
        Instant nearest = null;
        for (int candidateYear = year - 1; candidateYear <= year + 1; candidateYear++) {
            try {
                Instant candidate = LocalDateTime.of(candidateYear, month, day, hour, minute).toInstant(ZoneOffset.UTC);
                if (nearest == null || distance(candidate, messageTime).compareTo(distance(nearest, messageTime)) < 0) {
                    nearest = candidate;
                }
            } catch (DateTimeException e) {
                // 29 February in a normal year, or a date that never exists
            }
        }
        return nearest;
    }

    private static Duration distance(Instant a, Instant b) {
        return Duration.between(a, b).abs();
    }
}
