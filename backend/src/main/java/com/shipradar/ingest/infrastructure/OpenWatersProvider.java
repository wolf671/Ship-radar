package com.shipradar.ingest.infrastructure;

import com.shipradar.ingest.application.AisProvider;
import com.shipradar.ingest.application.AisSink;
import com.shipradar.ingest.application.IngestProperties;
import com.shipradar.ingest.application.LiveAreas;
import com.shipradar.ingest.application.ProviderHealth;
import com.shipradar.ingest.domain.Area;
import com.shipradar.ingest.domain.PositionReport;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Ships near India and the main chokepoints, from Open Waters AIS. One thread asks for one part of an area after the other,
 * each at most once a minute. When the limits allow less, the parts take turns.
 */
@Component
class OpenWatersProvider implements AisProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenWatersProvider.class);

    static final Duration INTERVAL = Duration.ofSeconds(60);
    /** Between two calls, so that not all answers arrive at once. */
    private static final Duration PAUSE = Duration.ofSeconds(2);

    private record Turn(Area part, Instant due) {
    }

    private final OpenWatersApi api;
    private final LiveAreas areas;
    private final List<Area> parts;
    /** The time of the last position per ship. The same one arrives again until the ship is heard again. */
    private final Map<Integer, Instant> last = new HashMap<>();
    private Thread thread;
    private volatile ProviderHealth health = new ProviderHealth(false, null, null);

    OpenWatersProvider(OpenWatersApi api, LiveAreas areas, IngestProperties properties) {
        this.api = api;
        this.areas = areas;
        this.parts = parts(properties.openWaters().hasToken());
    }

    /** One call may cover 100 square degrees, or 400 with a token. */
    static List<Area> parts(boolean token) {
        return Area.WATCHED.stream().flatMap(area -> area.split(token ? 400 : 100).stream()).toList();
    }

    static String bbox(Area area) {
        return String.format(Locale.ROOT, "%.4f,%.4f,%.4f,%.4f", area.minLat(), area.minLon(), area.maxLat(), area.maxLon());
    }

    @Override
    public String name() {
        return IngestProperties.OPENWATERS;
    }

    @Override
    public void start(AisSink sink) {
        Optional<String> problem = api.problem();
        if (problem.isPresent()) {
            log.warn("Open Waters: {}", problem.get());
            health = new ProviderHealth(false, problem.get(), Instant.now());
            areas.firstRoundDone();
            return;
        }
        thread = Thread.ofVirtual().name("open-waters").start(() -> run(sink));
    }

    private void run(AisSink sink) {
        Deque<Turn> queue = new ArrayDeque<>();
        parts.forEach(part -> queue.add(new Turn(part, Instant.now())));
        try {
            for (int polled = 0; ; polled++) {
                Turn turn = queue.removeFirst();
                sleepUntil(turn.due());
                for (Duration wait = api.take(true); !wait.isZero(); wait = api.take(true)) {
                    Thread.sleep(wait);
                }
                queue.addLast(new Turn(turn.part(), Instant.now().plus(INTERVAL)));
                poll(turn.part(), sink);
                if (polled == parts.size() - 1 || !health.up()) {
                    areas.firstRoundDone();
                }
                Thread.sleep(PAUSE);
            }
        } catch (InterruptedException e) {
            // The application stops
        }
    }

    private static void sleepUntil(Instant time) throws InterruptedException {
        Duration wait = Duration.between(Instant.now(), time);
        if (wait.isPositive()) {
            Thread.sleep(wait);
        }
    }

    private void poll(Area part, AisSink sink) {
        try {
            areas.heard(part, deliver(api.area(bbox(part)), sink), Instant.now());
            health = new ProviderHealth(true, health.lastError(), health.lastErrorAt());
        } catch (RuntimeException e) {
            log.warn("Open Waters: no answer for {}: {}", part.name(), e.getMessage());
            health = new ProviderHealth(false, e.getMessage(), Instant.now());
        }
    }

    /** Returns how many ships it contained. Passes on only those that were heard since the last time. */
    int deliver(JsonNode answer, AisSink sink) {
        if (answer == null || !answer.path("features").isArray()) {
            throw new IllegalArgumentException("Open Waters sent no list of ships");
        }
        last.values().removeIf(Instant.now().minus(Duration.ofHours(1))::isAfter);
        int ships = 0;
        for (JsonNode feature : answer.path("features")) {
            Optional<PositionReport> position = OpenWatersMessages.position(feature);
            if (position.isEmpty()) {
                continue;
            }
            ships++;
            Instant known = last.get(position.get().mmsi());
            if (known == null || known.isBefore(position.get().ts())) {
                last.put(position.get().mmsi(), position.get().ts());
                OpenWatersMessages.vessel(feature).ifPresent(sink::vessel);
                sink.position(position.get());
            }
        }
        return ships;
    }

    @Override
    public void stop() {
        if (thread != null) {
            thread.interrupt();
        }
    }

    @Override
    public ProviderHealth health() {
        return health;
    }
}
