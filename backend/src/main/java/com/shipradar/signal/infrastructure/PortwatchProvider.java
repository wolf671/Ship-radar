package com.shipradar.signal.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.signal.application.SignalBatch;
import com.shipradar.signal.application.SignalBatch.PortDay;
import com.shipradar.signal.application.SignalProperties;
import com.shipradar.signal.application.SignalProvider;
import com.shipradar.signal.application.SignalSourceException;
import com.shipradar.signal.application.SignalStore;
import com.shipradar.signal.application.SignalStore.Place;
import com.shipradar.signal.domain.Severity;
import com.shipradar.signal.domain.SignalEvent;
import com.shipradar.signal.domain.SignalType;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Ships per day through chokepoints and calls per day in ports, from the ArcGIS layers of IMF PortWatch. They are
 * updated weekly, and the newest days are provisional.
 */
@Component
class PortwatchProvider implements SignalProvider {

    private static final Logger log = LoggerFactory.getLogger(PortwatchProvider.class);
    private static final String CHOKEPOINT_LAYER = "Daily_Chokepoints_Data";
    private static final String PORT_LAYER = "Daily_Ports_Data";
    private static final int MAX_PAGES = 50;
    /** The next weekly update usually comes well before this. */
    private static final Duration VALID = Duration.ofDays(14);

    private final SignalHttp http;
    private final SignalStore store;
    private final URI url;
    private final Map<String, Cached> cache = new HashMap<>();
    private boolean idsChecked;

    /** @param edited when PortWatch last changed the layer */
    private record Cached(long edited, List<JsonNode> rows) {
    }

    PortwatchProvider(SignalHttp http, SignalStore store, SignalProperties properties) {
        this.http = http;
        this.store = store;
        this.url = properties.portwatch().url();
    }

    @Override
    public String name() {
        return "portwatch";
    }

    @Override
    public Duration interval() {
        return Duration.ofHours(12);
    }

    @Override
    public SignalBatch fetch(Instant now) {
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        Map<String, Place> chokepoints = byPortwatchId(store.chokepoints());
        Map<String, Place> ports = byPortwatchId(store.ports());
        if (!idsChecked) {
            warnAboutMissing("PortWatch_chokepoints_database", chokepoints);
            warnAboutMissing("PortWatch_ports_database", ports);
            idsChecked = true;
        }
        // Long enough for the 4 weeks one year before data that is some weeks old
        List<JsonNode> passages = rows(CHOKEPOINT_LAYER, "n_total", chokepoints.keySet(), today.minusDays(430));
        List<JsonNode> calls = rows(PORT_LAYER, "portcalls", ports.keySet(), today.minusDays(35));
        return batch(passages, calls, chokepoints, ports, now, DataOrigin.LIVE_OTHER);
    }

    @Override
    public SignalBatch read(JsonNode fixture, Instant recordedAt) {
        return batch(fixture.path("chokepoints").valueStream().toList(), fixture.path("ports").valueStream().toList(),
                byPortwatchId(store.chokepoints()), byPortwatchId(store.ports()), recordedAt, DataOrigin.REPLAY);
    }

    static SignalBatch batch(List<JsonNode> passages, List<JsonNode> calls, Map<String, Place> chokepoints,
            Map<String, Place> ports, Instant now, DataOrigin origin) {
        Map<String, TreeMap<LocalDate, Integer>> perDay = new HashMap<>();
        for (JsonNode row : passages) {
            JsonNode a = row.path("attributes");
            if (a.path("n_total").isNumber()) {
                perDay.computeIfAbsent(a.path("portid").asString(), id -> new TreeMap<>())
                        .put(LocalDate.parse(a.path("date").asString()), a.path("n_total").asInt());
            }
        }
        List<SignalEvent> events = new ArrayList<>();
        perDay.forEach((id, days) -> {
            if (chokepoints.containsKey(id)) {
                SignalEvent event = event(chokepoints.get(id), days, now, origin);
                if (event != null) {
                    events.add(event);
                }
            }
        });
        List<PortDay> portDays = calls.stream().map(row -> row.path("attributes"))
                .filter(a -> ports.containsKey(a.path("portid").asString()) && a.path("portcalls").isNumber())
                .map(a -> new PortDay(ports.get(a.path("portid").asString()).id(),
                        LocalDate.parse(a.path("date").asString()), null, a.path("portcalls").asInt(), origin))
                .toList();
        return new SignalBatch(events, portDays, true);
    }

    private static SignalEvent event(Place place, TreeMap<LocalDate, Integer> days, Instant now, DataOrigin origin) {
        LocalDate last = days.lastKey();
        Double week = mean(days, last, 7);
        Double month = mean(days, last, 28);
        // 52 weeks earlier, so that the same weekdays are compared
        Double lastYear = mean(days, last.minusWeeks(52), 28);
        if (week == null || month == null) {
            log.warn("Too few days for {} in PortWatch", place.name());
            return null;
        }
        Map<String, Object> payload = new HashMap<>();
        payload.put("asOf", last.toString());
        payload.put("last7Days", week);
        payload.put("last28Days", month);
        payload.put("lastYear", lastYear);
        String title = String.format(Locale.ROOT, "%s: %.0f ships a day, %.0f in the last 4 weeks", place.name(), week,
                month) + (lastYear == null ? "" : String.format(Locale.ROOT, ", %.0f a year ago", lastYear));
        return new SignalEvent(SignalType.CHOKEPOINT, place.id() + ":" + last,
                Severity.chokepoint(week, month, lastYear), title, null, null, null, place.id(), now, now.plus(VALID),
                payload, origin);
    }

    /** The mean of the days up to and including {@code last}, or null when more than a quarter is missing. */
    private static Double mean(TreeMap<LocalDate, Integer> days, LocalDate last, int count) {
        Collection<Integer> values = days.subMap(last.minusDays(count - 1), true, last, true).values();
        return values.size() < count * 0.75 ? null
                : values.stream().mapToInt(Integer::intValue).average().orElseThrow();
    }

    /** Asks for the rows only when PortWatch has changed the layer since the last time. */
    private List<JsonNode> rows(String layer, String value, Set<String> ids, LocalDate since) {
        if (ids.isEmpty()) {
            return List.of();
        }
        JsonNode description = checked(http.get(layer(layer, ""), Map.of("f", "json")));
        Set<String> fields = description.path("fields").valueStream().map(f -> f.path("name").asString())
                .collect(Collectors.toSet());
        if (!fields.containsAll(Set.of("date", "portid", value))) {
            throw new SignalSourceException("PortWatch changed the fields of " + layer, false);
        }
        long edited = description.path("editingInfo").path("dataLastEditDate").asLong(0);
        Cached cached = cache.get(layer);
        if (cached != null && edited != 0 && cached.edited() == edited) {
            return cached.rows();
        }
        log.info("PortWatch {} changed {}, fields {}", layer, Instant.ofEpochMilli(edited), fields);
        List<JsonNode> rows = query(layer, in(ids) + " AND date >= DATE '" + since + "'", "date,portid," + value,
                "portid,date");
        cache.put(layer, new Cached(edited, rows));
        return rows;
    }

    private void warnAboutMissing(String layer, Map<String, Place> places) {
        if (places.isEmpty()) {
            return;
        }
        Set<String> found = new HashSet<>();
        query(layer, in(places.keySet()), "portid", "portid")
                .forEach(row -> found.add(row.path("attributes").path("portid").asString()));
        places.forEach((id, place) -> {
            if (!found.contains(id)) {
                log.warn("PortWatch does not know {} ({})", id, place.name());
            }
        });
    }

    private List<JsonNode> query(String layer, String where, String fields, String order) {
        List<JsonNode> rows = new ArrayList<>();
        for (int page = 0; page < MAX_PAGES; page++) {
            JsonNode answer = checked(http.get(layer(layer, "/query"), Map.of("f", "json", "where", where, "outFields",
                    fields, "orderByFields", order, "returnGeometry", false, "resultOffset", rows.size())));
            JsonNode features = answer.path("features");
            features.forEach(rows::add);
            if (!answer.path("exceededTransferLimit").asBoolean(false) || features.isEmpty()) {
                return rows;
            }
        }
        throw new SignalSourceException("PortWatch has too many pages in " + layer, false);
    }

    private URI layer(String name, String path) {
        return URI.create(url + "/" + name + "/FeatureServer/0" + path);
    }

    /** ArcGIS reports errors with status 200. */
    private static JsonNode checked(JsonNode answer) {
        if (answer.has("error")) {
            throw new SignalSourceException(
                    "PortWatch reported error " + answer.path("error").path("code").asInt(0), false);
        }
        return answer;
    }

    /** The ids go into a query, so anything unexpected is left out. */
    private static Map<String, Place> byPortwatchId(List<Place> places) {
        return places.stream().filter(p -> p.portwatchId() != null && p.portwatchId().matches("[a-z]+\\d+"))
                .collect(Collectors.toMap(Place::portwatchId, Function.identity()));
    }

    private static String in(Set<String> ids) {
        return ids.stream().sorted().collect(Collectors.joining("','", "portid IN ('", "')"));
    }
}
