package com.shipradar.signal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shipradar.DatabaseTest;
import com.shipradar.common.domain.DataOrigin;
import com.shipradar.language.api.LanguageProvider;
import com.shipradar.language.application.LanguageModel;
import com.shipradar.language.application.LanguageModel.Headline;
import com.shipradar.language.application.LanguageModel.TaggedNews;
import com.shipradar.language.application.LanguageModel.Tags;
import com.shipradar.risk.application.MlScorer.MlUnavailableException;
import com.shipradar.signal.application.SignalBatch.PortDay;
import com.shipradar.signal.application.SignalStore.Cell;
import com.shipradar.signal.application.SignalStore.NewsTag;
import com.shipradar.signal.application.SignalStore.Waiting;
import com.shipradar.signal.domain.SignalEvent;
import com.shipradar.signal.domain.SignalType;
import com.shipradar.system.application.DataSourceStatusPort;
import com.shipradar.system.application.SystemProperties;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Polling, congestion and storage on a real database. */
@DatabaseTest
@Transactional
class SignalPollerTest {

    @Autowired
    private List<SignalProvider> providers;

    @Autowired
    private CongestionService congestion;

    @Autowired
    private SimulatedIncidents incidents;

    @Autowired
    private SignalStore store;

    @Autowired
    private DataSourceStatusPort status;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private SignalProperties properties;

    @Autowired
    private JsonMapper json;

    @Autowired
    private JdbcClient jdbc;

    private final LanguageModel ml = mock(LanguageModel.class);

    private SignalBatch tagged(String... titles) {
        List<SignalEvent> news = Stream.of(titles).map(title -> new SignalEvent(SignalType.NEWS, title, 0.3, title, null,
                null, "LKCMB", null, Instant.now(), Instant.now().plusSeconds(3600), Map.of("domain", "a.example"),
                DataOrigin.LIVE_OTHER)).toList();
        return new NewsTagger(store, ml).tag("news", new SignalBatch(news, List.of(), false));
    }

    private void answer(LanguageProvider provider) {
        when(ml.tag(any())).thenAnswer(call -> new TaggedNews(call.<List<Headline>>getArgument(0).stream()
                .map(h -> new Tags(h.id(), !h.title().equals("cup"), List.of("suez", "INNSA", "hormuz"), "SECURITY", 0.8))
                .toList(), provider));
    }

    @Test
    void anLlmTagsEachHeadlineOnce() {
        answer(LanguageProvider.ANTHROPIC);
        store.save("news", tagged("a", "cup"), Instant.now());

        assertThat(store.llmTags("news", List.of("a", "cup", "b"))).containsOnly(
                Map.entry("a", new NewsTag(0.8, "INNSA", "suez", true, "SECURITY", LanguageProvider.ANTHROPIC)),
                Map.entry("cup", new NewsTag(0, "INNSA", "suez", false, "SECURITY", LanguageProvider.ANTHROPIC)));
        assertThat(tagged("a", "b").events()).allSatisfy(event -> assertThat(event.severity()).isEqualTo(0.8));
        verify(ml).tag(List.of(new Headline("1", "b", "a.example")));
        verify(ml, times(2)).tag(any());
    }

    @Test
    void headlinesWithKeywordTagsAreAskedAgain() {
        answer(LanguageProvider.TEMPLATE);
        store.save("news", tagged("a"), Instant.now());
        assertThat(store.llmTags("news", List.of("a"))).isEmpty();
    }

    @Test
    void headlinesGoToMlInTensAndKeepTheirKeywordTagsAfterAFailure() {
        String[] titles = IntStream.range(0, 25).mapToObj(i -> "title " + i).toArray(String[]::new);
        answer(LanguageProvider.ANTHROPIC);
        assertThat(tagged(titles).events()).hasSize(25);
        verify(ml, times(3)).tag(any());

        reset(ml);
        when(ml.tag(any())).thenThrow(new MlUnavailableException("down", true));
        assertThat(tagged(titles).events()).hasSize(25).allSatisfy(event -> {
            assertThat(event.severity()).isEqualTo(0.3);
            assertThat(event.locode()).isEqualTo("LKCMB");
        });
        verify(ml, times(1)).tag(any());
    }

    private SignalPoller offline() {
        when(ml.tag(any())).thenThrow(new MlUnavailableException("down", true));
        NewsTagger tagger = new NewsTagger(store, ml);
        return new SignalPoller(providers, congestion, incidents, store, tagger, status, transaction, properties,
                new SystemProperties("offline"), json);
    }

    @Test
    void offlineAllFiveTypesComeFromFixturesAndOurOwnData() {
        waiting(1, "SIMULATED", 0.1);
        SignalPoller poller = offline();

        for (SignalProvider provider : providers) {
            assertThat(poller.run(provider.name(), () -> poller.batch(provider))).isTrue();
        }
        assertThat(poller.run(CongestionService.SOURCE, congestion::measure)).isTrue();

        assertThat(jdbc.sql("SELECT DISTINCT type FROM signal_event WHERE valid_to > now()").query(String.class).set())
                .containsExactlyInAnyOrder("WEATHER", "DISASTER", "NEWS", "CHOKEPOINT", "CONGESTION");
        assertThat(jdbc.sql("SELECT DISTINCT data_origin FROM signal_event").query(String.class).set())
                .containsExactlyInAnyOrder("REPLAY", "SYNTHETIC", "SIMULATED");
        assertThat(jdbc.sql("SELECT source FROM data_source_status WHERE last_success_at IS NOT NULL"
                + " AND records_last_run > 0").query(String.class).set())
                .contains("open-meteo", "gdacs", "gdelt", "portwatch", "ais");
        assertThat(jdbc.sql("SELECT count(*) FROM signal_event WHERE type = 'NEWS' AND related_locode = 'LKCMB'"
                + " AND lat IS NOT NULL").query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void simulatedIncidentsAreMarkedAndRunOnlyWithTheSimulator() {
        assertThat(incidents.active()).isFalse();

        assertThat(offline().run(SimulatedIncidents.SOURCE, incidents::create)).isTrue();

        assertThat(jdbc.sql("SELECT count(*) FROM signal_event WHERE source = 'simulated-incidents' AND lat IS NOT NULL"
                + " AND data_origin = 'SIMULATED' AND title LIKE '[Simulated] %'").query(Integer.class).single()).isEqualTo(6);
    }

    @Test
    void errorsAreRecordedAndHideUnexpectedDetails() {
        SignalPoller poller = offline();

        assertThat(poller.run("a", () -> {
            throw new SignalSourceException("a.example answered 500", true);
        })).isFalse();
        assertThat(poller.run("b", () -> {
            throw new IllegalStateException("secret detail");
        })).isFalse();

        assertThat(jdbc.sql("SELECT last_error FROM data_source_status WHERE source IN ('a', 'b') ORDER BY source")
                .query(String.class).list()).containsExactly("a.example answered 500", "Unexpected error");
    }

    @Test
    void congestionIsAsRealAsTheVessels() {
        waiting(1, "SIMULATED", 0.1);
        waiting(2, "LIVE_DIGITRAFFIC", 0.2);
        waiting(3, "LIVE_DIGITRAFFIC", 8.0);

        assertThat(store.waiting()).containsExactly(
                new Waiting("INNSA", "Nhava Sheva", 2, null, DataOrigin.SIMULATED));
        assertThat(congestion.measure().events()).singleElement().satisfies(event -> {
            assertThat(event.severity()).isCloseTo(0.667, within(0.001));
            assertThat(event.title()).isEqualTo("Nhava Sheva: 2 vessels waiting");
            assertThat(event.origin()).isEqualTo(DataOrigin.SIMULATED);
        });
    }

    @Test
    void usualCongestionIgnoresTodayOldDaysAndOtherOrigins() {
        waiting(1, "SIMULATED", 0.1);
        jdbc.sql("""
                INSERT INTO port_congestion_daily (port_locode, day, vessels_waiting, source, data_origin) VALUES
                    ('INNSA', current_date, 90, 'ais', 'SIMULATED'), ('INNSA', current_date - 1, 10, 'ais', 'SIMULATED'),
                    ('INNSA', current_date - 7, 10, 'ais', 'SIMULATED'), ('INNSA', current_date - 8, 90, 'ais', 'SIMULATED'),
                    ('INNSA', current_date - 2, 90, 'ais', 'LIVE_OTHER')
                """).update();

        assertThat(store.waiting()).singleElement().satisfies(port -> assertThat(port.usual()).isEqualTo(10));
    }

    @Test
    void theHighestCountOfTheDayStaysAndSourcesKeepTheirOwnRow() {
        LocalDate day = LocalDate.parse("2026-12-20");
        store.save("ais", portDay(day, 4, null, DataOrigin.SIMULATED), Instant.now());
        store.save("ais", portDay(day, 2, null, DataOrigin.SIMULATED), Instant.now());
        store.save("portwatch", portDay(day, null, 9, DataOrigin.LIVE_OTHER), Instant.now());

        assertThat(rows()).containsExactly("ais 4 null SIMULATED", "portwatch null 9 LIVE_OTHER");

        store.save("ais", portDay(day, 1, null, DataOrigin.LIVE_DIGITRAFFIC), Instant.now());
        assertThat(rows()).contains("ais 1 null LIVE_DIGITRAFFIC");
    }

    @Test
    void completeAnswersEndWhatIsGoneAndOthersOnlyWhatHasAnotherOrigin() {
        store.save("s", batch(true, event("a", DataOrigin.LIVE_OTHER), event("b", DataOrigin.LIVE_OTHER)),
                Instant.now());
        store.save("s", batch(true, event("b", DataOrigin.LIVE_OTHER)), Instant.now());
        assertThat(valid()).containsExactly("b");

        store.save("s", batch(false, event("c", DataOrigin.LIVE_OTHER)), Instant.now());
        assertThat(valid()).containsExactly("b", "c");

        store.save("s", batch(false, event("d", DataOrigin.SYNTHETIC)), Instant.now());
        assertThat(valid()).containsExactly("d");

        store.save("s", batch(true), Instant.now());
        assertThat(valid()).isEmpty();
    }

    @Test
    void restartsWaitOnlyAfterALiveRun() {
        assertThat(store.lastLiveSuccess("s")).isEmpty();
        status.recordSuccess("s", 0);
        assertThat(store.lastLiveSuccess("s")).isPresent();
        store.save("s", batch(true, event("a", DataOrigin.REPLAY)), Instant.now());
        assertThat(store.lastLiveSuccess("s")).isEmpty();
    }

    @Test
    void cellsWithPortsComeFirstAndUseThePositionOfThePort() {
        jdbc.sql("INSERT INTO vessel (mmsi, data_origin) VALUES (1, 'REPLAY')").update();
        jdbc.sql("INSERT INTO vessel_position (mmsi, ts, lat, lon, data_origin) VALUES (1, now(), -0.2, 60.7, 'REPLAY')")
                .update();

        List<Cell> cells = store.cells(100);
        assertThat(cells).contains(new Cell(-0.5, 60.5, null), new Cell(18.91732, 72.93965, "INNSA"));
        assertThat(cells.subList(0, 13)).allSatisfy(cell -> assertThat(cell.locode()).isNotNull());
        assertThat(cells.subList(13, cells.size())).allSatisfy(cell -> assertThat(cell.locode()).isNull());
        assertThat(store.cells(3)).hasSize(3);
    }

    private void waiting(int mmsi, String origin, double sog) {
        jdbc.sql("INSERT INTO vessel (mmsi, data_origin) VALUES (?, ?)").params(mmsi, origin).update();
        jdbc.sql("""
                INSERT INTO vessel_position (mmsi, ts, lat, lon, sog, data_origin)
                SELECT ?, now(), ST_Y(ST_Centroid(geom::geometry)), ST_X(ST_Centroid(geom::geometry)), ?, ?
                FROM anchorage WHERE port_locode = 'INNSA' LIMIT 1
                """).params(mmsi, sog, origin).update();
    }

    private List<String> rows() {
        return jdbc.sql("""
                SELECT concat_ws(' ', source, coalesce(vessels_waiting::text, 'null'),
                                 coalesce(portwatch_calls::text, 'null'), data_origin)
                FROM port_congestion_daily WHERE port_locode = 'INNSA' ORDER BY source
                """).query(String.class).list();
    }

    private List<String> valid() {
        return jdbc.sql("SELECT external_id FROM signal_event WHERE source = 's' AND valid_to > ? ORDER BY external_id")
                .param(Instant.now().atOffset(ZoneOffset.UTC)).query(String.class).list();
    }

    private static SignalBatch portDay(LocalDate day, Integer waiting, Integer calls, DataOrigin origin) {
        return new SignalBatch(List.of(), List.of(new PortDay("INNSA", day, waiting, calls, origin)), false);
    }

    private static SignalBatch batch(boolean complete, SignalEvent... events) {
        return new SignalBatch(List.of(events), List.of(), complete);
    }

    private static SignalEvent event(String id, DataOrigin origin) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        return new SignalEvent(SignalType.DISASTER, id, 0.2, id, 1.0, 1.0, "INNSA", null, now.minusSeconds(60),
                now.plus(Duration.ofHours(1)), Map.of(), origin);
    }
}
