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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

class GdeltProviderTest extends HttpSourceTest {

    private static final JsonNode FIXTURE = fixture("gdelt");

    @Override
    SignalProvider provider(SignalHttp http, SignalProperties properties) {
        return new GdeltProvider(http, properties);
    }

    @Override
    void stubAnswers() {
        server.stubFor(get(urlPathEqualTo("/gdelt")).willReturn(okJson(FIXTURE.toString())));
    }

    @Override
    Instant now() {
        return recordedAt(FIXTURE);
    }

    @Test
    void readsTheFixtureAndMarksItAsMadeUp() {
        List<SignalEvent> events = provider().read(FIXTURE, now()).events();

        assertThat(events).hasSize(10).allSatisfy(event -> {
            assertThat(event.origin()).isEqualTo(DataOrigin.SYNTHETIC);
            assertThat(event.title()).startsWith("[Demo]");
            assertThat(event.severity()).isIn(0.1, 0.3);
        });
        assertThat(events).extracting(SignalEvent::locode).contains("LKCMB", "INNSA", "INMUN", "INMAA");
        assertThat(events).extracting(SignalEvent::chokepoint).contains("hormuz", "bab_el_mandeb", "malacca");
    }

    @Test
    void theQueriesTakeTurns() {
        stubAnswers();
        SignalProvider provider = provider();
        for (int run = 0; run < GdeltProvider.QUERIES.size(); run++) {
            provider.fetch(now());
        }

        assertThat(GdeltProvider.QUERIES).hasSize(6).allSatisfy(query ->
                server.verify(1, getRequestedFor(urlPathEqualTo("/gdelt")).withQueryParam("query", equalTo(query))));
    }

    @Test
    void theSameTitleCountsOnce() {
        assertThat(parse("Storm hits  port", "https://a.example/1", "storm hits port", "https://b.example/2"))
                .singleElement().satisfies(event -> assertThat(event.title()).isEqualTo("Storm hits port"));
    }

    @Test
    void noArticlesIsNoError() {
        assertThat(GdeltProvider.parse(JSON.readTree("{}"), now(), DataOrigin.LIVE_OTHER)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", "data:text/html,x", "ftp://a.example/", "https:", "not a link", ""})
    void onlyWebLinksAreKept(String url) {
        assertThat(parse("Title", url)).singleElement()
                .satisfies(event -> assertThat(event.payload().get("url")).isNull());
    }

    @ParameterizedTest
    @CsvSource({"'a\u0000b\u202Ec', a b c", "'  many \t spaces\n', many spaces", "<b>x</b>, <b>x</b>"})
    void titlesBecomeOneCleanLine(String title, String clean) {
        assertThat(UntrustedText.clean(title)).isEqualTo(clean);
    }

    @Test
    void longTitlesAreCut() {
        assertThat(UntrustedText.clean("x".repeat(5000))).hasSize(300).endsWith("…");
    }

    private List<SignalEvent> parse(String... titlesAndUrls) {
        var answer = JSON.createObjectNode();
        for (int i = 0; i < titlesAndUrls.length; i += 2) {
            answer.withArray("articles").addObject().put("title", titlesAndUrls[i]).put("url", titlesAndUrls[i + 1])
                    .put("seendate", "20261225T080000Z");
        }
        return GdeltProvider.parse(answer, now(), DataOrigin.LIVE_OTHER);
    }

    /** ml uses the same rules, see ml/app/llm/news.py. */
    @Test
    void keywordRulesMatchTheContract() throws Exception {
        JsonNode vectors = JSON.readTree(Files.readString(Path.of("../contracts/test-vectors/news-tags.json")));
        for (JsonNode headline : vectors.path("headlines")) {
            String title = headline.path("title").asString();
            SignalEvent event = GdeltProvider.parse(JSON.valueToTree(Map.of("articles", List.of(Map.of("title", title)))),
                    now(), DataOrigin.LIVE_OTHER).getFirst();

            List<String> locations = new ArrayList<>();
            headline.path("locations").forEach(location -> locations.add(location.asString()));
            assertThat(event.severity()).as(title).isEqualTo(headline.path("severity").asDouble());
            assertThat(event.locode()).as(title).isEqualTo(
                    locations.stream().filter(l -> l.equals(l.toUpperCase())).findFirst().orElse(null));
            assertThat(event.chokepoint()).as(title).isEqualTo(
                    locations.stream().filter(l -> !l.equals(l.toUpperCase())).findFirst().orElse(null));
        }
    }
}
