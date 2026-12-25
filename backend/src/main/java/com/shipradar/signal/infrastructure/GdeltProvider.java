package com.shipradar.signal.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.signal.application.SignalBatch;
import com.shipradar.signal.application.SignalProperties;
import com.shipradar.signal.application.SignalProvider;
import com.shipradar.signal.domain.Severity;
import com.shipradar.signal.domain.SignalEvent;
import com.shipradar.signal.domain.SignalType;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * News titles from GDELT. It often refuses requests (429), even a minute apart. So each run sends one query, and the
 * six queries take turns: every one of them runs every 30 minutes.
 */
@Component
class GdeltProvider implements SignalProvider {

    static final List<String> QUERIES = List.of(
            "(\"Strait of Hormuz\" OR \"Bab el-Mandeb\" OR \"Red Sea\") shipping",
            "\"Malacca Strait\" shipping",
            "(\"Nhava Sheva\" OR JNPT OR Mundra) port",
            "(Chennai OR Colombo) port",
            "\"port congestion\"",
            "Baltic port");

    private static final Duration VALID = Duration.ofHours(24);
    private static final DateTimeFormatter SEEN = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'");
    private static final Map<String, String> CHOKEPOINTS = ordered("hormuz", "hormuz", "mandeb", "bab_el_mandeb",
            "red sea", "bab_el_mandeb", "malacca", "malacca", "suez", "suez");
    private static final Map<String, String> PORTS = ordered("nhava sheva", "INNSA", "jnpt", "INNSA", "mundra", "INMUN",
            "chennai", "INMAA", "colombo", "LKCMB");

    private final SignalHttp http;
    private final SignalProperties.Gdelt properties;
    private int next;

    GdeltProvider(SignalHttp http, SignalProperties properties) {
        this.http = http;
        this.properties = properties.gdelt();
    }

    @Override
    public String name() {
        return "gdelt";
    }

    @Override
    public Duration interval() {
        return Duration.ofMinutes(5);
    }

    @Override
    public SignalBatch fetch(Instant now) {
        String query = QUERIES.get(next);
        next = (next + 1) % QUERIES.size();
        JsonNode answer = http.get(properties.url(), Map.of("query", query, "mode", "artlist", "format", "json",
                "maxrecords", 50, "timespan", "24h", "sort", "datedesc"), properties.timeout(),
                properties.retryDelay());
        return new SignalBatch(parse(answer, now, DataOrigin.LIVE_OTHER), List.of(), false);
    }

    /** The headlines in the fixture are made up. */
    @Override
    public SignalBatch read(JsonNode fixture, Instant recordedAt) {
        return new SignalBatch(parse(fixture, recordedAt, DataOrigin.SYNTHETIC), List.of(), false);
    }

    /** Many sites publish the same article, so the title identifies it. */
    static List<SignalEvent> parse(JsonNode answer, Instant now, DataOrigin origin) {
        Map<String, SignalEvent> events = new LinkedHashMap<>();
        for (JsonNode article : answer.path("articles")) {
            String title = UntrustedText.clean(article.path("title").asString(""));
            if (title.isEmpty()) {
                continue;
            }
            String text = title.toLowerCase(Locale.ROOT);
            String id = UUID.nameUUIDFromBytes(text.getBytes(StandardCharsets.UTF_8)).toString();
            Instant seen = seen(article.path("seendate").asString(""), now);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("url", UntrustedText.link(article.path("url").asString("")));
            payload.put("domain", UntrustedText.clean(article.path("domain").asString("")));
            events.putIfAbsent(id, new SignalEvent(SignalType.NEWS, id, Severity.news(title), title, null, null,
                    find(PORTS, text), find(CHOKEPOINTS, text), seen, seen.plus(VALID), payload, origin));
        }
        return new ArrayList<>(events.values());
    }

    private static Instant seen(String text, Instant now) {
        try {
            Instant seen = LocalDateTime.parse(text, SEEN).toInstant(ZoneOffset.UTC);
            return seen.isAfter(now) ? now : seen;
        } catch (DateTimeParseException e) {
            return now;
        }
    }

    private static String find(Map<String, String> names, String text) {
        return names.entrySet().stream().filter(n -> text.contains(n.getKey())).map(Map.Entry::getValue).findFirst()
                .orElse(null);
    }

    private static Map<String, String> ordered(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }
}
