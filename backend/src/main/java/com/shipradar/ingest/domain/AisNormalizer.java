package com.shipradar.ingest.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/** Turns AIS "not available" values into null and drops reports that cannot be used. */
public final class AisNormalizer {

    /** Older positions would be purged at once, so storing them is pointless. */
    static final Duration MAX_AGE = Duration.ofHours(48);

    /** A clock that runs ahead would otherwise hide every later position of the vessel. */
    static final Duration MAX_AHEAD = Duration.ofMinutes(5);

    private static final int MAX_TEXT = 120;

    private AisNormalizer() {
    }

    public static Optional<PositionReport> position(PositionReport r, Instant now) {
        // lat 91 and lon 181 mean "not available". The negated form also rejects NaN.
        if (!validMmsi(r.mmsi()) || !(Math.abs(r.lat()) <= 90) || !(Math.abs(r.lon()) <= 180)) {
            return Optional.empty();
        }
        if (r.ts() == null || r.ts().isBefore(now.minus(MAX_AGE)) || r.ts().isAfter(now.plus(MAX_AHEAD))) {
            return Optional.empty();
        }
        return Optional.of(new PositionReport(r.mmsi(), r.ts(), r.lat(), r.lon(), sog(r.sog()), cog(r.cog()),
                range(r.heading(), 0, 359), range(r.navStatus(), 0, 15), r.origin(), text(r.source())));
    }

    public static Optional<VesselStatic> vessel(VesselStatic v) {
        if (!validMmsi(v.mmsi())) {
            return Optional.empty();
        }
        return Optional.of(new VesselStatic(v.mmsi(), positive(v.imo()), text(v.name()), text(v.callSign()),
                positive(v.shipType()), positive(v.lengthM()), positive(v.widthM()), positive(v.draughtM()),
                text(v.destination()), v.reportedEta(), v.origin(), text(v.source())));
    }

    /** 102.3 means "not available" and 102.2 means "102.2 knots or more", which no ship reaches. */
    static Double sog(Double sog) {
        return sog != null && sog >= 0 && sog < 102.2 ? sog : null;
    }

    /** 360 means "not available". */
    static Double cog(Double cog) {
        return cog != null && cog >= 0 && cog < 360 ? cog : null;
    }

    /** Heading 511 means "not available". */
    private static Integer range(Integer value, int min, int max) {
        return value != null && value >= min && value <= max ? value : null;
    }

    private static Integer positive(Integer value) {
        return value != null && value > 0 ? value : null;
    }

    private static Double positive(Double value) {
        return value != null && value > 0 && value < 1000 ? value : null;
    }

    /** AIS pads text with @. PostgreSQL rejects NUL characters. */
    static String text(String raw) {
        if (raw == null) {
            return null;
        }
        String clean = raw.replaceAll("[@\\p{Cntrl}]+", " ").strip();
        if (clean.isEmpty()) {
            return null;
        }
        return clean.length() > MAX_TEXT ? clean.substring(0, MAX_TEXT) : clean;
    }

    private static boolean validMmsi(int mmsi) {
        return mmsi >= 1 && mmsi <= 999_999_999;
    }
}
