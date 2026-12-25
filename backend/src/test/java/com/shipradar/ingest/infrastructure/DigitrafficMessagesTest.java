package com.shipradar.ingest.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.ingest.domain.PositionReport;
import com.shipradar.ingest.domain.VesselStatic;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Payloads recorded on 2026-12-25. Source: Fintraffic / digitraffic.fi, license CC 4.0 BY. */
class DigitrafficMessagesTest {

    private final JsonMapper json = new JsonMapper();

    @Test
    void readsARecordedMqttLocation() {
        assertThat(DigitrafficMessages.fromMqtt("vessels-v2/273122040/location", json.readTree("""
                {"cog": 78.3, "heading": 82, "lat": 59.841342, "lon": 25.48569, "navStat": 0, "posAcc": true,
                 "raim": false, "rot": 0, "sog": 12.5, "time": 1798193095}
                """), DataOrigin.LIVE_DIGITRAFFIC)).contains(new PositionReport(273122040,
                        Instant.parse("2026-12-25T10:04:55Z"), 59.841342, 25.48569, 12.5, 78.3, 82, 0,
                        DataOrigin.LIVE_DIGITRAFFIC));
    }

    @Test
    void readsARecordedMqttMetadata() {
        assertThat(DigitrafficMessages.fromMqtt("vessels-v2/230202000/metadata", json.readTree("""
                {"callSign": "OIVR", "destination": "FIRAA ROADS", "draught": 71, "eta": 831936, "imo": 8503503,
                 "name": "STEEL", "posType": 3, "refA": 124, "refB": 36, "refC": 17, "refD": 11,
                 "timestamp": 1798193096585, "type": 70}
                """), DataOrigin.LIVE_DIGITRAFFIC)).contains(new VesselStatic(230202000, 8503503, "STEEL", "OIVR", 70,
                        160.0, 28.0, 7.1, "FIRAA ROADS", Instant.parse("2026-12-22T07:00:00Z"),
                        DataOrigin.LIVE_DIGITRAFFIC));
    }

    @Test
    void draughtIsInDecimetres() {
        assertThat(DigitrafficMessages.fromRestVessel(json.readTree("""
                {"callSign": "YLDL", "destination": "SELAA", "draught": 68, "eta": 840192, "imo": 9155872,
                 "mmsi": 275546000, "name": "DREAMLAND", "posType": 1, "referencePointA": 83, "referencePointB": 7,
                 "referencePointC": 6, "referencePointD": 7, "shipType": 70, "timestamp": 1798107494004}
                """))).satisfies(vessel -> {
                    assertThat(vessel.draughtM()).isEqualTo(6.8);
                    assertThat(vessel.lengthM()).isEqualTo(90);
                    assertThat(vessel.widthM()).isEqualTo(13);
                    assertThat(vessel.shipType()).isEqualTo(70);
                });
    }

    @Test
    void readsARecordedRestLocation() {
        assertThat(DigitrafficMessages.fromRestLocation(json.readTree("""
                {"mmsi": 230679000, "type": "Feature", "geometry": {"type": "Point", "coordinates": [24.516038, 65.666982]},
                 "properties": {"mmsi": 230679000, "sog": 0.0, "cog": 34.1, "navStat": 5, "rot": 0, "posAcc": true,
                                "raim": false, "heading": 185, "timestamp": 32, "timestampExternal": 1798192835598}}
                """))).isEqualTo(new PositionReport(230679000, Instant.ofEpochMilli(1798192835598L), 65.666982,
                        24.516038, 0.0, 34.1, 185, 5, DataOrigin.LIVE_DIGITRAFFIC));
    }

    @Test
    void ignoresTheStatusTopicAndRejectsBrokenMessages() {
        assertThat(DigitrafficMessages.fromMqtt("vessels-v2/status", json.readTree("{\"updated\": 1}"),
                DataOrigin.LIVE_DIGITRAFFIC)).isEmpty();
        assertThatThrownBy(() -> DigitrafficMessages.fromMqtt("vessels-v2/1/location", json.readTree("{\"time\": 1}"),
                DataOrigin.LIVE_DIGITRAFFIC)).isInstanceOf(IllegalArgumentException.class);
    }
}
