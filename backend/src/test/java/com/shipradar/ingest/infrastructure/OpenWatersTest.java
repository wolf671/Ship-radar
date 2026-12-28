package com.shipradar.ingest.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.ingest.application.AisSink;
import com.shipradar.ingest.application.IngestProperties;
import com.shipradar.ingest.application.LiveAreas;
import com.shipradar.ingest.domain.PositionReport;
import com.shipradar.ingest.domain.VesselStatic;
import com.shipradar.system.application.SystemProperties;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * vessels.json holds 7 of the ships recorded on 2026-12-26 off Singapore. Source: Open Waters AIS
 * (https://openwaters.io/ais/), AISHub, BarentsWatch (NLOD), and the volunteer database (ODbL 1.0).
 */
class OpenWatersTest {

    private final JsonMapper json = new JsonMapper();
    private final List<PositionReport> positions = new ArrayList<>();
    private final List<VesselStatic> vessels = new ArrayList<>();
    private final List<String> requests = new ArrayList<>();
    private final AisSink sink = new AisSink() {
        @Override
        public void position(PositionReport report) {
            positions.add(report);
        }

        @Override
        public void vessel(VesselStatic vessel) {
            vessels.add(vessel);
        }
    };
    private HttpServer server;
    private int status = 200;
    private String retryAfter;
    private String body = "{}";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestURI() + " | " + exchange.getRequestHeaders().getFirst("User-Agent") + " | "
                    + exchange.getRequestHeaders().getFirst("Authorization"));
            if (retryAfter != null) {
                exchange.getResponseHeaders().add("Retry-After", retryAfter);
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void readsTheSavedAnswer() throws IOException {
        OpenWatersProvider provider = provider(api("auto", "", "a@example.org"));

        assertThat(provider.deliver(saved(), sink)).as("without aisstream, the buoy and the invalid number").isEqualTo(4);

        assertThat(positions).extracting(PositionReport::mmsi, PositionReport::source).containsExactly(
                tuple(477263300, "udp"), tuple(563073310, "aishub"), tuple(636020249, "udp"),
                tuple(636013814, "barentswatch"));
        assertThat(positions.getFirst()).isEqualTo(new PositionReport(477263300, Instant.parse("2026-12-26T13:08:30Z"),
                1.2496366666666667, 103.804765, 0.2, 356.4, 286, 1, DataOrigin.LIVE_OTHER, "udp"));
        assertThat(vessels.getFirst()).isEqualTo(new VesselStatic(477263300, 9695119, "SIMAG SHANGHAI", "VRYH2", 70, 180.0,
                27.0, 6.6, "AEW ANCHORAGE", Instant.parse("2026-12-26T08:00:00Z"), DataOrigin.LIVE_OTHER, "udp"));
        assertThat(vessels.get(2).name()).as("a ship that sent no static data yet").isNull();
    }

    @Test
    void passesAPositionOnOnce() {
        OpenWatersProvider provider = provider(api("auto", "", "a@example.org"));
        String ship = """
                {"features": [{"geometry": {"coordinates": [72.5, 18.5]},
                  "properties": {"mmsi": 419000001, "kind": "vessel", "source": "aishub", "seen": "%s"}}]}""";
        Instant now = Instant.now();

        for (Instant seen : List.of(now, now, now.minusSeconds(60), now.plusSeconds(60))) {
            assertThat(provider.deliver(json.readTree(ship.formatted(seen)), sink)).isEqualTo(1);
        }

        assertThat(positions).extracting(PositionReport::ts).containsExactly(now, now.plusSeconds(60));
        assertThatThrownBy(() -> provider.deliver(json.readTree("{}"), sink)).hasMessageContaining("no list of ships");
    }

    @Test
    void particularsFillTheGapsOfTheAisData() {
        assertThat(OpenWatersMessages.vessel(json.readTree("""
                {"geometry": null, "properties": {"mmsi": 419000001, "kind": "vessel", "source": "station:x", "name": "AIS NAME",
                  "seen": "2026-12-26T10:00:00Z", "eta": "01-02 03:00",
                  "particulars": {"registered_name": "REGISTERED", "callsign": "VTAA", "length": 120, "beam": 20}}}
                """))).contains(new VesselStatic(419000001, null, "AIS NAME", "VTAA", null, 120.0, 20.0, null, null,
                        Instant.parse("2027-01-02T03:00:00Z"), DataOrigin.LIVE_OTHER, "station"));
    }

    @Test
    void theAreasFitIntoTheLimits() {
        assertThat(OpenWatersProvider.parts(false)).hasSize(10);
        assertThat(OpenWatersProvider.parts(true)).hasSize(6);
        assertThat(OpenWatersProvider.bbox(OpenWatersProvider.parts(false).getFirst()))
                .isEqualTo("8.0000,66.0000,16.0000,78.0000");
    }

    @Test
    void saysWhoIsAskingAndSendsTheToken() {
        api("auto", "", "a@example.org").area("1,2,3,4");
        api("auto", "token-1", "a@example.org").vessel(2300001);

        assertThat(requests).containsExactly(
                "/v1/vessels?kind=vessel&max_age=30m&bbox=1,2,3,4 | ship-risk-radar/1.0 (a@example.org) | null",
                "/v1/vessels/002300001 | ship-risk-radar/1.0 (a@example.org) | Bearer token-1");
    }

    @Test
    void waitsAsLongAsTheServerAsksAfterTooManyCalls() {
        OpenWatersApi api = api("auto", "", "a@example.org");
        assertThat(api.take(true)).isZero();
        status = 429;
        retryAfter = "300";

        assertThatThrownBy(() -> api.area("1,2,3,4")).isInstanceOf(RestClientException.class).hasMessageContaining("429");

        assertThat(api.take(true)).isBetween(Duration.ofSeconds(295), Duration.ofSeconds(301));
        assertThat(api.take(false)).isPositive();
    }

    @Test
    void anUnknownShipIsNoError() {
        OpenWatersApi api = api("auto", "", "a@example.org");
        status = 404;
        assertThat(api.vessel(419000001)).isNull();
        assertThat(api.take(false)).isZero();
    }

    @Test
    void asksNothingInOfflineModeOrWithoutAContact() {
        for (OpenWatersApi api : List.of(api("offline", "", "a@example.org"), api("auto", "", ""))) {
            OpenWatersProvider provider = provider(api);
            provider.start(sink);

            assertThat(provider.health().up()).isFalse();
            assertThat(provider.health().lastError()).startsWith("Disabled: ");
            assertThatThrownBy(() -> api.area("1,2,3,4")).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> api.vessel(1)).isInstanceOf(IllegalStateException.class);
        }
        assertThat(requests).isEmpty();
    }

    private JsonNode saved() throws IOException {
        try (InputStream file = getClass().getResourceAsStream("/openwaters/vessels.json")) {
            return json.readTree(file);
        }
    }

    private OpenWatersProvider provider(OpenWatersApi api) {
        return new OpenWatersProvider(api, new LiveAreas(), properties("", ""));
    }

    private OpenWatersApi api(String demoMode, String token, String contact) {
        return new OpenWatersApi(RestClient.builder(), properties(token, contact), new SystemProperties(demoMode), json, "1.0");
    }

    private IngestProperties properties(String token, String contact) {
        return new IngestProperties(List.of("openwaters"), "auto", 100, 5, ".", null, null, null, null,
                new IngestProperties.OpenWaters(token, contact,
                        URI.create("http://localhost:" + server.getAddress().getPort())));
    }
}
