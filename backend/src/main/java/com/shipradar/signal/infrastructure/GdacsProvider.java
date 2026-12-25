package com.shipradar.signal.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.signal.application.SignalBatch;
import com.shipradar.signal.application.SignalProperties;
import com.shipradar.signal.application.SignalProvider;
import com.shipradar.signal.domain.Severity;
import com.shipradar.signal.domain.SignalEvent;
import com.shipradar.signal.domain.SignalType;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Earthquakes, cyclones, floods, volcanoes, wildfires and droughts of the last 7 days from GDACS. */
@Component
class GdacsProvider implements SignalProvider {

    private static final Logger log = LoggerFactory.getLogger(GdacsProvider.class);
    private static final int PAGE_SIZE = 100;
    private static final int MAX_PAGES = 20;
    /** For events that go on: the next runs extend it. */
    private static final Duration VALID = Duration.ofHours(24);

    private final SignalHttp http;
    private final URI url;

    GdacsProvider(SignalHttp http, SignalProperties properties) {
        this.http = http;
        this.url = properties.gdacs().url();
    }

    @Override
    public String name() {
        return "gdacs";
    }

    @Override
    public Duration interval() {
        return Duration.ofMinutes(30);
    }

    @Override
    public SignalBatch fetch(Instant now) {
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        // By id, because an event can move to the next page between two requests
        Map<String, SignalEvent> events = new HashMap<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            // Without alertlevel, GDACS leaves out green events
            JsonNode answer = http.get(url, Map.of("eventlist", "EQ;TC;FL;VO;WF;DR", "alertlevel", "green;orange;red",
                    "fromdate", today.minusDays(7), "todate", today, "pagenumber", page, "pagesize", PAGE_SIZE));
            parse(answer, now, DataOrigin.LIVE_OTHER).forEach(e -> events.put(e.externalId(), e));
            if (answer.path("features").size() < PAGE_SIZE) {
                return new SignalBatch(List.copyOf(events.values()), List.of(), true);
            }
        }
        log.warn("GDACS has more than {} pages, the rest is ignored", MAX_PAGES);
        return new SignalBatch(List.copyOf(events.values()), List.of(), false);
    }

    @Override
    public SignalBatch read(JsonNode fixture, Instant recordedAt) {
        return new SignalBatch(parse(fixture, recordedAt, DataOrigin.REPLAY), List.of(), true);
    }

    static List<SignalEvent> parse(JsonNode answer, Instant now, DataOrigin origin) {
        List<SignalEvent> events = new ArrayList<>();
        for (JsonNode feature : answer.path("features")) {
            try {
                events.add(event(feature, now, origin));
            } catch (RuntimeException e) {
                // One odd event must not cost us the others
                log.warn("Skipped a GDACS event: {}", e.getMessage());
            }
        }
        return events;
    }

    private static SignalEvent event(JsonNode feature, Instant now, DataOrigin origin) {
        JsonNode p = feature.path("properties");
        JsonNode position = feature.path("geometry").path("coordinates");
        String type = p.path("eventtype").asString();
        String level = p.path("alertlevel").asString();
        Instant from = time(p.path("fromdate").asString());
        Instant to = time(p.path("todate").asString());
        boolean current = p.path("iscurrent").asBoolean();
        String details = p.path("severitydata").path("severitytext").asString("");

        Map<String, Object> payload = new HashMap<>();
        payload.put("eventType", type);
        payload.put("alertLevel", level);
        payload.put("details", UntrustedText.clean(details));
        payload.put("url", UntrustedText.link(p.path("url").path("report").asString("")));
        return new SignalEvent(SignalType.DISASTER,
                type + ":" + p.path("eventid").asLong() + ":" + p.path("episodeid").asLong(),
                Severity.disaster(level), UntrustedText.clean(p.path("name").asString()), position.path(1).asDouble(),
                position.path(0).asDouble(), null, null, from, current ? now.plus(VALID) : to.isBefore(from) ? from : to,
                payload, origin);
    }

    /** GDACS sends UTC without saying so. */
    private static Instant time(String text) {
        return LocalDateTime.parse(text).toInstant(ZoneOffset.UTC);
    }
}
