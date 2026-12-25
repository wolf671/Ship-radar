package com.shipradar.signal.infrastructure;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.signal.application.SignalProperties;
import com.shipradar.signal.application.SignalProvider;
import com.shipradar.signal.application.SignalSourceException;
import com.shipradar.signal.application.SignalStore;
import com.shipradar.signal.application.SignalStore.Cell;
import com.shipradar.signal.domain.SignalEvent;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class WeatherProviderTest extends HttpSourceTest {

    private static final JsonNode FIXTURE = fixture("open-meteo");
    private static final Instant NOON = Instant.parse("2026-12-25T12:00:00Z");

    @Override
    SignalProvider provider(SignalHttp http, SignalProperties properties) {
        SignalStore store = mock();
        when(store.cells(anyInt())).thenReturn(FIXTURE.path("cells").valueStream()
                .map(c -> new Cell(c.path("lat").asDouble(), c.path("lon").asDouble(),
                        c.path("locode").asStringOpt().orElse(null))).toList());
        return new WeatherProvider(http, store, properties);
    }

    @Override
    void stubAnswers() {
        server.stubFor(get(urlPathEqualTo("/marine")).willReturn(okJson(FIXTURE.path("marine").toString())));
        server.stubFor(get(urlPathEqualTo("/wind")).willReturn(okJson(FIXTURE.path("wind").toString())));
    }

    @Override
    Instant now() {
        return recordedAt(FIXTURE);
    }

    @Test
    void readsTheFixture() {
        List<SignalEvent> events = provider().read(FIXTURE, now()).events();

        assertThat(events).hasSize(20).allSatisfy(event -> {
            assertThat(event.origin()).isEqualTo(DataOrigin.REPLAY);
            assertThat(event.severity()).isBetween(0.0, 1.0);
            assertThat(event.title()).matches("Waves up to \\d+\\.\\d m, wind up to \\d+ m/s");
        });
        assertThat(events).extracting(SignalEvent::locode).contains("INNSA", "FIHEL");
        assertThat(events).anySatisfy(event -> assertThat(event.severity()).isPositive());
    }

    @Test
    void sendsAllPlacesInOneRequestPerService() {
        stubAnswers();

        assertThat(provider().fetch(now()).events()).hasSize(20)
                .allSatisfy(event -> assertThat(event.origin()).isEqualTo(DataOrigin.LIVE_OTHER));
        server.verify(1, getRequestedFor(urlPathEqualTo("/marine")).withQueryParam("cell_selection", equalTo("sea")));
        server.verify(1, getRequestedFor(urlPathEqualTo("/wind")).withQueryParam("wind_speed_unit", equalTo("ms")));
    }

    @Test
    void usesTheHighestWavesOfTheNext24Hours() {
        // Earlier and later waves are higher, but do not count
        JsonNode marine = JSON.readTree("""
                {"hourly": {"time": ["2026-12-25T10:00", "2026-12-25T12:00", "2026-12-26T12:00", "2026-12-26T13:00"],
                            "wave_height": [9.0, 3.0, 4.0, 9.0]}}
                """);

        assertThat(WeatherProvider.parse(List.of(new Cell(18.5, 72.5, null)), marine, JSON.readTree("{}"), NOON,
                DataOrigin.LIVE_OTHER)).singleElement().satisfies(event -> {
                    assertThat(event.severity()).isEqualTo(0.5);
                    assertThat(event.title()).isEqualTo("Waves up to 4.0 m");
                });
    }

    @Test
    void placesWithoutWavesAreLeftOut() {
        JsonNode marine = JSON.readTree(
                "{\"hourly\": {\"time\": [\"2026-12-25T12:00\"], \"wave_height\": [null]}}");

        assertThat(WeatherProvider.parse(List.of(new Cell(60.5, 24.5, null)), marine, marine, NOON,
                DataOrigin.LIVE_OTHER)).isEmpty();
    }

    @Test
    void anAnswerForOtherPlacesIsRefused() {
        assertThatThrownBy(() -> WeatherProvider.parse(List.of(), JSON.readTree("{}"), JSON.readTree("{}"), NOON,
                DataOrigin.LIVE_OTHER)).isInstanceOf(SignalSourceException.class);
    }
}
