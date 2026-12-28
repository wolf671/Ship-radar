package com.shipradar.common.api;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.port.api.Port;
import com.shipradar.port.application.PortQueries;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.signal.application.SignalQueries;
import com.shipradar.signal.domain.SignalType;
import com.shipradar.stream.application.StreamHub;
import com.shipradar.vessel.api.MapVessel;
import com.shipradar.vessel.api.Position;
import com.shipradar.vessel.api.SimulatedClock;
import com.shipradar.vessel.api.VesselDetail;
import com.shipradar.vessel.api.VesselSummary;
import com.shipradar.vessel.application.VesselFilter;
import com.shipradar.vessel.application.VesselParticulars;
import com.shipradar.vessel.application.VesselQueries;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

@ApiMocks
class ControllersTest {

    private static final Instant TS = Instant.parse("2026-12-25T10:00:00Z");
    private static final Position POSITION =
            new Position(TS, 18.9, 72.8, 0.1, null, 1, null, DataOrigin.SIMULATED);
    private static final VesselSummary VESSEL =
            new VesselSummary(999000001, "DEMO", 70, 200.0, POSITION, null, DataOrigin.SIMULATED);
    private static final Port PORT =
            new Port("INNSA", "Nhava Sheva", "IN", 18.95, 72.95, null, "IMF PortWatch", null);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private VesselQueries vessels;

    @Autowired
    private VesselParticulars particulars;

    @Autowired
    private PortQueries ports;

    @Autowired
    private SignalQueries signals;

    @Autowired
    private StreamHub hub;

    @Test
    void vesselListPassesTheFiltersOn() throws Exception {
        when(vessels.list(any(), anyInt(), anyInt())).thenReturn(new PageResponse<>(List.of(VESSEL), 1, 10, 5));

        mvc.perform(get("/api/v1/vessels?bbox=68,-5.5,80,25&q=demo&origin=SIMULATED&riskLevel=HIGH&limit=10&offset=5"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"items": [{"mmsi": 999000001, "name": "DEMO", "shipType": 70, "lengthM": 200.0, "risk": null,
                            "position": {"ts": "2026-12-25T10:00:00Z", "lat": 18.9, "lon": 72.8, "sog": 0.1,
                                         "cog": null, "navStatus": 1, "source": null, "dataOrigin": "SIMULATED"},
                            "dataOrigin": "SIMULATED"}],
                         "total": 1, "limit": 10, "offset": 5}
                        """, JsonCompareMode.STRICT));

        verify(vessels).list(new VesselFilter(List.of(68.0, -5.5, 80.0, 25.0), "demo", DataOrigin.SIMULATED,
                RiskLevel.HIGH), 10, 5);
    }

    @Test
    void vesselListHasDefaults() throws Exception {
        mvc.perform(get("/api/v1/vessels")).andExpect(status().isOk());

        verify(vessels).list(new VesselFilter(null, null, null, null), 500, 0);
    }

    @Test
    void theMapIsNotAVesselNumber() throws Exception {
        when(vessels.map(List.of(68.0, -5.5, 80.0, 25.0))).thenReturn(List.of(new MapVessel(1, null, null, 18.9, 72.8,
                null, null, null, null, DataOrigin.LIVE_OTHER)));

        mvc.perform(get("/api/v1/vessels/map?bbox=68,-5.5,80,25"))
                .andExpect(content().json("""
                        [{"mmsi": 1, "name": null, "lengthM": null, "lat": 18.9, "lon": 72.8, "sog": null, "cog": null,
                          "riskLevel": null, "riskScore": null, "dataOrigin": "LIVE_OTHER"}]
                        """, JsonCompareMode.STRICT));
        mvc.perform(get("/api/v1/vessels/map?bbox=68,x,80,25")).andExpect(status().isBadRequest());
    }

    @Test
    void openingAShipAsksForItsParticularsOnlyWhenOpenWatersFoundIt() throws Exception {
        when(vessels.detail(1)).thenReturn(Optional.of(detail(DataOrigin.LIVE_OTHER)));
        when(vessels.detail(2)).thenReturn(Optional.of(detail(DataOrigin.LIVE_DIGITRAFFIC)));
        when(particulars.refresh(1)).thenReturn(true);

        mvc.perform(get("/api/v1/vessels/1")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/vessels/2")).andExpect(status().isOk());

        verify(particulars).refresh(1);
        verify(particulars, never()).refresh(2);
        verify(vessels, times(2)).detail(1);
    }

    private static VesselDetail detail(DataOrigin origin) {
        return new VesselDetail(new VesselSummary(1, null, null, null, null, null, origin), null, null, null, null, null,
                null, null, null, null, null);
    }

    @Test
    void vesselDetailIsFlat() throws Exception {
        when(vessels.detail(999000001)).thenReturn(Optional.of(
                new VesselDetail(VESSEL, 9111111, "CALL", 32.0, 11.5, "IN NSA", "INNSA", 812.5, new SimulatedClock(TS, 10),
                        TS, null)));

        mvc.perform(get("/api/v1/vessels/999000001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mmsi").value(999000001))
                .andExpect(jsonPath("$.position.lat").value(18.9))
                .andExpect(jsonPath("$.remainingNm").value(812.5))
                .andExpect(jsonPath("$.simulatedClock.speedup").value(10))
                .andExpect(jsonPath("$.destLocode").value("INNSA"));
    }

    @Test
    void trackIsGeoJson() throws Exception {
        when(vessels.exists(1)).thenReturn(true);
        when(vessels.track(1, 6)).thenReturn(List.of(POSITION,
                new Position(TS.plusSeconds(60), 19.0, 72.9, null, null, null, null, DataOrigin.LIVE_DIGITRAFFIC)));

        mvc.perform(get("/api/v1/vessels/1/track"))
                .andExpect(content().json("""
                        {"type": "Feature",
                         "geometry": {"type": "LineString", "coordinates": [[72.8, 18.9], [72.9, 19.0]]},
                         "properties": {"mmsi": 1, "times": ["2026-12-25T10:00:00Z", "2026-12-25T10:01:00Z"],
                                        "speeds": [0.1, null], "dataOrigin": "SIMULATED"}}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void trackWithOnePointHasNoLine() throws Exception {
        when(vessels.exists(1)).thenReturn(true);
        when(vessels.track(1, 48)).thenReturn(List.of(POSITION));

        mvc.perform(get("/api/v1/vessels/1/track?hours=48"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"type": "Feature", "geometry": null,
                         "properties": {"mmsi": 1, "times": [], "speeds": [], "dataOrigin": null}}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void portDetailIsFlat() throws Exception {
        when(ports.port("INNSA")).thenReturn(Optional.of(PORT));

        mvc.perform(get("/api/v1/ports/INNSA"))
                .andExpect(content().json("""
                        {"locode": "INNSA", "name": "Nhava Sheva", "country": "IN", "lat": 18.95, "lon": 72.95,
                         "congestionIdx": null, "source": "IMF PortWatch", "dataOrigin": null, "waitingVessels": []}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void otherParametersArePassedOn() throws Exception {
        when(ports.port("INNSA")).thenReturn(Optional.of(PORT));

        mvc.perform(get("/api/v1/ports/INNSA/congestion?days=7")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/risk/top?locode=INNSA")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/signals?type=WEATHER&since=2026-12-25T10:00:00Z")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/chokepoints")).andExpect(status().isOk());

        verify(ports).congestion("INNSA", 7);
        verify(vessels).topRisk(20, "INNSA");
        verify(signals).list(SignalType.WEATHER, TS, false, 200, 0);
        verify(ports).chokepoints();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/vessels?bbox=1,2,3", "/vessels?bbox=1,2,3,4,5", "/vessels?bbox=a,b,c,d", "/vessels?bbox=1,,3,4",
        "/vessels?bbox=0,10,10,0", "/vessels?bbox=-181,0,0,1", "/vessels?bbox=0,0,0,91", "/vessels?bbox=NaN,0,0,1",
        "/vessels?origin=REAL", "/vessels?riskLevel=high", "/vessels?limit=0", "/vessels?limit=2001",
        "/vessels?limit=x", "/vessels?offset=-1", "/vessels/0", "/vessels/1000000000", "/vessels/abc",
        "/vessels/1/track?hours=0", "/vessels/1/track?hours=49", "/vessels/1/scores?hours=169",
        "/ports/innsa", "/ports/INNSA/congestion?days=91", "/risk/top?limit=101", "/risk/top?locode=' OR 1=1",
        "/signals?type=X", "/signals?since=yesterday", "/signals?active=maybe", "/signals?limit=1001"})
    void invalidInputIsAProblemDetail(String path) throws Exception {
        mvc.perform(get("/api/v1" + path))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").isNotEmpty());
    }

    @Test
    void validationErrorsNameTheParameter() throws Exception {
        mvc.perform(get("/api/v1/vessels?limit=0"))
                .andExpect(jsonPath("$.detail").value(containsString("limit must be")));
    }

    @ParameterizedTest
    @CsvSource({"/vessels/1", "/vessels/1/track", "/vessels/1/scores", "/ports/XXXXX", "/ports/XXXXX/congestion",
        "/nothing"})
    void unknownThingsAreNotFound(String path) throws Exception {
        mvc.perform(get("/api/v1" + path))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void wrongMethodIsAProblemDetail() throws Exception {
        mvc.perform(post("/api/v1/vessels"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void unexpectedErrorsHideTheCause() throws Exception {
        when(ports.ports()).thenThrow(new IllegalStateException("secret detail"));

        mvc.perform(get("/api/v1/ports"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Unexpected error"));
    }

    @Test
    void fullStreamIsAProblemDetailEvenForEventSource() throws Exception {
        when(hub.connect(any())).thenThrow(
                new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Too many open streams"));

        mvc.perform(get("/api/v1/stream/vessels").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void corsIsOffWithoutTheDevProfile() throws Exception {
        mvc.perform(get("/api/v1/ports").header("Origin", "http://localhost:4200"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }
}
