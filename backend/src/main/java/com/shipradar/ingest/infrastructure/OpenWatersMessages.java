package com.shipradar.ingest.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.ingest.domain.AisEta;
import com.shipradar.ingest.domain.PositionReport;
import com.shipradar.ingest.domain.VesselStatic;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/** Converts the GeoJSON features of https://openwaters.io/api/ais/ */
final class OpenWatersMessages {

    /**
     * Digitraffic ships come from Digitraffic itself. aisstream.io gives no terms for passing its data on, and shuts down on
     * 31 December 2026.
     */
    private static final Set<String> IGNORED = Set.of("digitraffic", "aisstream");

    private OpenWatersMessages() {
    }

    /** Empty for buoys, base stations and the like, for sources that we do not use, and without a position or a time. */
    static Optional<PositionReport> position(JsonNode feature) {
        JsonNode p = feature.path("properties");
        JsonNode coordinates = feature.path("geometry").path("coordinates");
        Instant seen = seen(p);
        if (!ship(p) || seen == null || !coordinates.path(0).isNumber() || !coordinates.path(1).isNumber()) {
            return Optional.empty();
        }
        return Optional.of(new PositionReport(p.path("mmsi").intValue(), seen, coordinates.get(1).doubleValue(),
                coordinates.get(0).doubleValue(), decimal(p, "sog"), decimal(p, "cog"), integer(p, "heading"),
                integer(p, "nav_status"), DataOrigin.LIVE_OTHER, source(p)));
    }

    /** Also reads the "particulars" of a single vessel, which come from registers, where the AIS data has gaps. */
    static Optional<VesselStatic> vessel(JsonNode feature) {
        JsonNode p = feature.path("properties");
        if (!ship(p)) {
            return Optional.empty();
        }
        JsonNode register = p.path("particulars");
        Instant seen = seen(p);
        return Optional.of(new VesselStatic(p.path("mmsi").intValue(), integer(p, "imo"),
                first(string(p, "name"), string(register, "registered_name")),
                first(string(p, "callsign"), string(register, "callsign")), integer(p, "type"),
                first(decimal(p, "length"), decimal(register, "length")),
                first(decimal(p, "beam"), decimal(register, "beam")), decimal(p, "draught"), string(p, "destination"),
                seen == null ? null : AisEta.parse(string(p, "eta"), seen), DataOrigin.LIVE_OTHER, source(p)));
    }

    /** MMSIs of ships begin with 2 to 7. Others are equipment, or our simulated ships. */
    private static boolean ship(JsonNode p) {
        int mmsi = p.path("mmsi").isInt() ? p.path("mmsi").intValue() : 0;
        return mmsi >= 200_000_000 && mmsi <= 799_999_999 && "vessel".equals(string(p, "kind")) && source(p) != null
                && !IGNORED.contains(source(p));
    }

    /** The kind of source, like "udp" for "udp:bd9b86b759dd". The credits are per kind. */
    private static String source(JsonNode p) {
        String source = string(p, "source");
        return source == null || source.isBlank() ? null : source.split(":", 2)[0];
    }

    private static Instant seen(JsonNode p) {
        String seen = string(p, "seen");
        try {
            return seen == null ? null : Instant.parse(seen);
        } catch (DateTimeException e) {
            return null;
        }
    }

    private static <T> T first(T value, T other) {
        return value == null ? other : value;
    }

    private static Double decimal(JsonNode json, String field) {
        JsonNode value = json.path(field);
        return value.isNumber() ? value.doubleValue() : null;
    }

    private static Integer integer(JsonNode json, String field) {
        JsonNode value = json.path(field);
        return value.isInt() ? value.intValue() : null;
    }

    private static String string(JsonNode json, String field) {
        JsonNode value = json.path(field);
        return value.isString() ? value.stringValue() : null;
    }
}
