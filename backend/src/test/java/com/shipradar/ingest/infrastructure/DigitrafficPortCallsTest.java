package com.shipradar.ingest.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.ingest.application.PortCall;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

class DigitrafficPortCallsTest {

    private final JsonMapper json = new JsonMapper();

    @Test
    void takesTheFirstArrivalAndTheLastDepartureAndRemovesNamesOfPeople() {
        PortCall call = DigitrafficPortCalls.convert((ObjectNode) json.readTree("""
                {"portCallId": 3399729, "portToVisit": "FIHEL", "imoLloyds": 9468889, "mmsi": 0,
                 "shipMasterArrival": "Some Person", "shipMasterDeparture": "Some Person",
                 "portAreaDetails": [
                   {"eta": "2026-12-22T04:45:00.000Z", "etaSource": "Port", "ata": null, "ataSource": null,
                    "etd": "2026-12-24T13:00:00.000Z", "atd": null},
                   {"eta": "2026-12-21T04:45:00.000Z", "etaSource": "Agent", "ata": "2026-12-21T05:00:00.000Z",
                    "ataSource": "Port", "etd": "2026-12-22T13:00:00.000Z", "atd": null}]}
                """));

        assertThat(call.sourceId()).isEqualTo("3399729");
        assertThat(call.mmsi()).isNull();
        assertThat(call.imo()).isEqualTo(9468889);
        assertThat(call.eta()).isEqualTo(Instant.parse("2026-12-21T04:45:00Z"));
        assertThat(call.etaSource()).isEqualTo("Agent");
        assertThat(call.ata()).isEqualTo(Instant.parse("2026-12-21T05:00:00Z"));
        assertThat(call.etd()).isEqualTo(Instant.parse("2026-12-24T13:00:00Z"));
        assertThat(call.atd()).isNull();
        assertThat(call.raw()).contains("portAreaDetails").doesNotContain("Some Person");
    }
}
