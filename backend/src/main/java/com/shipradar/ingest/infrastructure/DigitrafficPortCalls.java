package com.shipradar.ingest.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.ingest.application.PortCall;
import com.shipradar.ingest.application.PortCallProvider;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Finnish port calls, API v1. It will be removed after 2027-07-01. The successor /api/port-call/v2/visits is a pilot with
 * another format.
 */
@Component
class DigitrafficPortCalls implements PortCallProvider {

    private final DigitrafficApi api;

    DigitrafficPortCalls(DigitrafficApi api) {
        this.api = api;
    }

    @Override
    public String name() {
        return "digitraffic-port-call";
    }

    @Override
    public DataOrigin origin() {
        return DataOrigin.LIVE_DIGITRAFFIC;
    }

    @Override
    public List<PortCall> fetch() {
        List<PortCall> calls = new ArrayList<>();
        for (JsonNode call : api.get("/api/port-call/v1/port-calls").path("portCalls")) {
            if (call instanceof ObjectNode object && object.path("portCallId").isNumber()
                    && object.path("portToVisit").isString()) {
                calls.add(convert(object));
            }
        }
        return calls;
    }

    static PortCall convert(ObjectNode call) {
        // Names of people are not needed for risk scoring, so they are never stored
        call.remove(List.of("shipMasterArrival", "shipMasterDeparture"));

        // A call can cover several areas of a port: it starts with the first arrival and ends with the last departure
        JsonNode areas = call.path("portAreaDetails");
        JsonNode eta = pick(areas, "eta", true);
        JsonNode ata = pick(areas, "ata", true);
        return new PortCall(call.path("portCallId").asString(), positive(call, "mmsi"), positive(call, "imoLloyds"),
                call.path("portToVisit").stringValue(), time(eta, "eta"), time(ata, "ata"),
                time(pick(areas, "etd", false), "etd"), time(pick(areas, "atd", false), "atd"),
                string(eta, "etaSource"), string(ata, "ataSource"), call.toString());
    }

    private static JsonNode pick(JsonNode areas, String field, boolean earliest) {
        JsonNode best = null;
        for (JsonNode area : areas) {
            Instant time = time(area, field);
            if (time != null && (best == null || time.isBefore(time(best, field)) == earliest)) {
                best = area;
            }
        }
        return best;
    }

    private static Instant time(JsonNode area, String field) {
        String value = string(area, field);
        return value == null ? null : Instant.parse(value);
    }

    private static String string(JsonNode json, String field) {
        return json != null && json.path(field).isString() ? json.path(field).stringValue() : null;
    }

    private static Integer positive(JsonNode json, String field) {
        JsonNode value = json.path(field);
        return value.isInt() && value.intValue() > 0 ? value.intValue() : null;
    }
}
