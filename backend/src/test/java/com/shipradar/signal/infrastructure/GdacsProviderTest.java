package com.shipradar.signal.infrastructure;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.signal.application.SignalProperties;
import com.shipradar.signal.application.SignalProvider;
import com.shipradar.signal.domain.SignalEvent;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class GdacsProviderTest extends HttpSourceTest {

    private static final JsonNode FIXTURE = fixture("gdacs");
    private static final int EVENTS = FIXTURE.path("features").size();

    @Override
    SignalProvider provider(SignalHttp http, SignalProperties properties) {
        return new GdacsProvider(http, properties);
    }

    @Override
    void stubAnswers() {
        server.stubFor(get(urlPathEqualTo("/gdacs")).willReturn(okJson(FIXTURE.toString())));
    }

    @Override
    Instant now() {
        return recordedAt(FIXTURE);
    }

    @Test
    void readsTheFixture() {
        List<SignalEvent> events = provider().read(FIXTURE, now()).events();

        assertThat(events).hasSize(EVENTS).allSatisfy(event -> {
            assertThat(event.origin()).isEqualTo(DataOrigin.REPLAY);
            assertThat(event.externalId()).matches("(EQ|TC|FL|VO|WF|DR):\\d+:\\d+");
            assertThat(event.severity()).isIn(0.2, 0.6, 1.0);
            assertThat(event.lat()).isBetween(-90.0, 90.0);
            assertThat(event.lon()).isBetween(-180.0, 180.0);
            assertThat(event.validTo()).isAfterOrEqualTo(event.validFrom());
            assertThat((String) event.payload().get("url")).startsWith("https://www.gdacs.org/");
        });
        assertThat(events).anySatisfy(event -> assertThat(event.severity()).isEqualTo(0.6));
    }

    @Test
    void readsAllPages() {
        ObjectNode full = JSON.createObjectNode();
        for (int i = 0; i < 100; i++) {
            ObjectNode feature = (ObjectNode) FIXTURE.path("features").get(0).deepCopy();
            ((ObjectNode) feature.path("properties")).put("eventid", 5_000_000 + i);
            full.withArray("features").add(feature);
        }
        stubAnswers();
        server.stubFor(get(urlPathEqualTo("/gdacs")).withQueryParam("pagenumber", equalTo("1"))
                .willReturn(okJson(full.toString())));

        // The fixture is a real answer and contains one event twice
        assertThat(provider().fetch(now()).events()).hasSize(100 + EVENTS - 1);
        server.verify(2, getRequestedFor(urlPathEqualTo("/gdacs"))
                .withQueryParam("alertlevel", equalTo("green;orange;red"))
                .withQueryParam("eventlist", equalTo("EQ;TC;FL;VO;WF;DR")));
    }

    @Test
    void anOddEventDoesNotCostTheOthers() {
        JsonNode answer = FIXTURE.deepCopy();
        ((ObjectNode) answer.path("features").get(0).path("properties")).put("alertlevel", "Purple");

        assertThat(GdacsProvider.parse(answer, now(), DataOrigin.LIVE_OTHER)).hasSize(EVENTS - 1);
    }
}
