package com.shipradar.ingest.domain;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The ETA of AIS message 5: month, day, hour and minute in UTC, without a year. */
public final class AisEta {

    private AisEta() {
    }

    /** No voyage takes longer, so an ETA further ahead is an old one of last year. */
    private static final Duration LONGEST_VOYAGE = Duration.ofDays(60);
    private static final Pattern TEXT = Pattern.compile("(\\d\\d)-(\\d\\d)(?: (\\d\\d):(\\d\\d))?");

    /** Reads "MM-DD HH:MM" or "MM-DD". Null when the text is something else. */
    public static Instant parse(String eta, Instant messageTime) {
        Matcher m = TEXT.matcher(eta == null ? "" : eta);
        return !m.matches() ? null : nearest(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                m.group(3) == null ? 0 : Integer.parseInt(m.group(3)),
                m.group(4) == null ? 0 : Integer.parseInt(m.group(4)), messageTime);
    }

    /** Decodes the packed form. */
    public static Instant decode(int eta, Instant messageTime) {
        return nearest((eta >> 16) & 0x0F, (eta >> 11) & 0x1F, (eta >> 6) & 0x1F, eta & 0x3F, messageTime);
    }

    /**
     * Returns null when the ETA is not available. The year is the one that puts the ETA nearest to the message time:
     * crews often leave an old ETA in place, and "next occurrence" would move those a year ahead. For the same reason
     * the ETA is never further ahead than the longest voyage.
     */
    private static Instant nearest(int month, int day, int hour, int minute, Instant messageTime) {
        if (month == 0 || day == 0 || hour >= 24 || minute >= 60) {
            return null;
        }
        int year = messageTime.atZone(ZoneOffset.UTC).getYear();
        Instant nearest = null;
        for (int candidateYear = year - 1; candidateYear <= year + 1; candidateYear++) {
            try {
                Instant candidate = LocalDateTime.of(candidateYear, month, day, hour, minute).toInstant(ZoneOffset.UTC);
                if (candidate.isAfter(messageTime.plus(LONGEST_VOYAGE))) {
                    continue;
                }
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
