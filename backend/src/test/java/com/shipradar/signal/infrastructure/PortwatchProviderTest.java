package com.shipradar.signal.infrastructure;

import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.signal.application.SignalBatch;
import com.shipradar.signal.application.SignalProperties;
import com.shipradar.signal.application.SignalProvider;
import com.shipradar.signal.application.SignalSourceException;
import com.shipradar.signal.application.SignalStore;
import com.shipradar.signal.application.SignalStore.Place;
import com.shipradar.signal.domain.SignalEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class PortwatchProviderTest extends HttpSourceTest {

    private static final JsonNode FIXTURE = fixture("portwatch");
    private static final String CHOKEPOINTS = "/Daily_Chokepoints_Data/FeatureServer/0";
    private static final String PORTS = "/Daily_Ports_Data/FeatureServer/0";

    @Override
    SignalProvider provider(SignalHttp http, SignalProperties properties) {
        SignalStore store = mock();
        when(store.chokepoints()).thenReturn(List.of(new Place("hormuz", "Strait of Hormuz", "chokepoint6"),
                new Place("suez", "Suez Canal", "chokepoint1"), new Place("odd", "Odd", "1') OR ('1'='1")));
        when(store.ports()).thenReturn(List.of(new Place("INNSA", "Nhava Sheva", "port776"),
                new Place("XXNEW", "No id yet", null)));
        return new PortwatchProvider(http, store, properties);
    }

    @Override
    void stubAnswers() {
        description(CHOKEPOINTS, "n_total", 1);
        description(PORTS, "portcalls", 1);
        rows(CHOKEPOINTS, FIXTURE.path("chokepoints"));
        rows(PORTS, FIXTURE.path("ports"));
        server.stubFor(get(urlPathEqualTo("/PortWatch_chokepoints_database/FeatureServer/0/query"))
                .willReturn(okJson("{\"features\": []}")));
        server.stubFor(get(urlPathEqualTo("/PortWatch_ports_database/FeatureServer/0/query"))
                .willReturn(okJson("{\"features\": []}")));
    }

    private static void description(String layer, String value, long edited) {
        server.stubFor(get(urlPathEqualTo(layer)).willReturn(okJson("""
                {"fields": [{"name": "date"}, {"name": "portid"}, {"name": "%s"}],
                 "editingInfo": {"dataLastEditDate": %d}}
                """.formatted(value, edited))));
    }

    /** In two pages. */
    private static void rows(String layer, JsonNode rows) {
        ObjectNode first = JSON.createObjectNode().put("exceededTransferLimit", true);
        ObjectNode second = JSON.createObjectNode();
        int half = rows.size() / 2;
        for (int i = 0; i < rows.size(); i++) {
            (i < half ? first : second).withArray("features").add(rows.get(i));
        }
        server.stubFor(get(urlPathEqualTo(layer + "/query")).withQueryParam("resultOffset", equalTo("0"))
                .willReturn(okJson(first.toString())));
        server.stubFor(get(urlPathEqualTo(layer + "/query")).withQueryParam("resultOffset", equalTo("" + half))
                .willReturn(okJson(second.toString())));
    }

    @Override
    Instant now() {
        return recordedAt(FIXTURE);
    }

    @Test
    void readsTheFixture() {
        SignalBatch batch = provider().read(FIXTURE, now());

        Map<String, SignalEvent> events = batch.events().stream()
                .collect(Collectors.toMap(SignalEvent::chokepoint, event -> event));
        assertThat(events).containsOnlyKeys("hormuz", "suez");
        // Far below last year, although not below last month
        assertThat(events.get("hormuz").severity()).isEqualTo(1);
        assertThat(events.get("suez").severity()).isCloseTo(0.04, within(0.01));
        assertThat(events.get("hormuz").payload()).containsEntry("asOf", "2026-12-20");
        assertThat(events.get("hormuz").origin()).isEqualTo(DataOrigin.REPLAY);
        assertThat(batch.portDays()).hasSizeGreaterThan(20).allSatisfy(day -> {
            assertThat(day.locode()).isEqualTo("INNSA");
            assertThat(day.portwatchCalls()).isNotNull();
            assertThat(day.vesselsWaiting()).isNull();
        });
    }

    @Test
    void readsAllPagesAndSendsOnlyPlainIds() {
        stubAnswers();

        SignalBatch live = provider().fetch(now());

        assertThat(live.events()).hasSize(2);
        assertThat(live.portDays()).hasSameSizeAs(provider().read(FIXTURE, now()).portDays());
        server.verify(2, getRequestedFor(urlPathEqualTo(CHOKEPOINTS + "/query")).withQueryParam("where",
                equalTo("portid IN ('chokepoint1','chokepoint6') AND date >= DATE '2025-10-21'")));
    }

    @Test
    void rowsAreFetchedAgainOnlyAfterAChange() {
        stubAnswers();
        SignalProvider provider = provider();
        provider.fetch(now());
        server.resetRequests();

        assertThat(provider.fetch(now()).events()).hasSize(2);
        server.verify(2, anyRequestedFor(anyUrl()));

        description(CHOKEPOINTS, "n_total", 2);
        provider.fetch(now());
        server.verify(2, getRequestedFor(urlPathEqualTo(CHOKEPOINTS + "/query")));
        server.verify(0, getRequestedFor(urlPathEqualTo(PORTS + "/query")));
    }

    @Test
    void errorsAndChangedFieldsAreReported() {
        stubAnswers();
        description(CHOKEPOINTS, "ships", 1);
        assertThatThrownBy(() -> provider().fetch(now())).isInstanceOf(SignalSourceException.class)
                .hasMessage("PortWatch changed the fields of Daily_Chokepoints_Data");

        server.stubFor(get(urlPathEqualTo(CHOKEPOINTS)).willReturn(okJson("{\"error\": {\"code\": 400}}")));
        assertThatThrownBy(() -> provider().fetch(now())).isInstanceOf(SignalSourceException.class)
                .hasMessage("PortWatch reported error 400");
    }

    @Test
    void tooFewDaysMakeNoSignal() {
        JsonNode few = JSON.readTree("""
                [{"attributes": {"portid": "chokepoint1", "date": "2026-12-20", "n_total": 5}}]
                """);

        assertThat(PortwatchProvider.batch(few.valueStream().toList(), List.of(),
                Map.of("chokepoint1", new Place("suez", "Suez Canal", "chokepoint1")), Map.of(), now(),
                DataOrigin.LIVE_OTHER).events()).isEmpty();
        assertThat(LocalDate.parse("2026-12-20").minusWeeks(52).getDayOfWeek())
                .isEqualTo(LocalDate.parse("2026-12-20").getDayOfWeek());
    }
}
