package com.shipradar.ingest.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.ingest.domain.AisEta;
import com.shipradar.ingest.domain.AisMessage;
import com.shipradar.ingest.domain.PositionReport;
import com.shipradar.ingest.domain.VesselStatic;
import java.time.Instant;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/** Converts Digitraffic JSON. MQTT and REST use different field names for the same data. */
final class DigitrafficMessages {

    private static final Pattern TOPIC = Pattern.compile("vessels-v2/(\\d{1,9})/(location|metadata)");

    private DigitrafficMessages() {
    }

    /** Empty for topics without vessel data, such as vessels-v2/status. */
    static Optional<AisMessage> fromMqtt(String topic, JsonNode payload, DataOrigin origin) {
        Matcher matcher = TOPIC.matcher(topic);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        // MQTT payloads carry no MMSI
        int mmsi = Integer.parseInt(matcher.group(1));
        Instant time = mqttTime(topic, payload);
        return Optional.of(matcher.group(2).equals("location")
                ? new PositionReport(mmsi, time, required(payload, "lat"), required(payload, "lon"),
                        decimal(payload, "sog"), decimal(payload, "cog"), integer(payload, "heading"),
                        integer(payload, "navStat"), origin)
                : vessel(mmsi, payload, time, "type", "ref", origin));
    }

    /** Location "time" is in seconds, metadata "timestamp" in milliseconds. */
    static Instant mqttTime(String topic, JsonNode payload) {
        return topic.endsWith("/location") ? Instant.ofEpochSecond((long) required(payload, "time"))
                : Instant.ofEpochMilli((long) required(payload, "timestamp"));
    }

    /** @param feature one GeoJSON feature of /api/ais/v1/locations */
    static PositionReport fromRestLocation(JsonNode feature) {
        JsonNode p = feature.path("properties");
        JsonNode coordinates = feature.path("geometry").path("coordinates");
        if (coordinates.size() < 2) {
            throw new IllegalArgumentException("Location without coordinates");
        }
        // "timestamp" is only the second of the minute
        return new PositionReport((int) required(p, "mmsi"), Instant.ofEpochMilli((long) required(p, "timestampExternal")),
                coordinates.get(1).doubleValue(), coordinates.get(0).doubleValue(), decimal(p, "sog"),
                decimal(p, "cog"), integer(p, "heading"), integer(p, "navStat"), DataOrigin.LIVE_DIGITRAFFIC);
    }

    /** @param vessel one element of /api/ais/v1/vessels */
    static VesselStatic fromRestVessel(JsonNode vessel) {
        return vessel((int) required(vessel, "mmsi"), vessel, Instant.ofEpochMilli((long) required(vessel, "timestamp")),
                "shipType", "referencePoint", DataOrigin.LIVE_DIGITRAFFIC);
    }

    private static VesselStatic vessel(int mmsi, JsonNode json, Instant time, String typeField, String refPrefix,
            DataOrigin origin) {
        Integer eta = integer(json, "eta");
        Double draught = decimal(json, "draught");
        return new VesselStatic(mmsi, integer(json, "imo"), string(json, "name"), string(json, "callSign"),
                integer(json, typeField), sum(json, refPrefix + "A", refPrefix + "B"),
                sum(json, refPrefix + "C", refPrefix + "D"),
                // Decimetres
                draught == null ? null : draught / 10,
                string(json, "destination"), eta == null ? null : AisEta.decode(eta, time), origin);
    }

    private static double required(JsonNode json, String field) {
        Double value = decimal(json, field);
        if (value == null) {
            throw new IllegalArgumentException("Missing number '" + field + "'");
        }
        return value;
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

    private static Double sum(JsonNode json, String a, String b) {
        Double first = decimal(json, a);
        Double second = decimal(json, b);
        return first == null || second == null ? null : first + second;
    }
}
