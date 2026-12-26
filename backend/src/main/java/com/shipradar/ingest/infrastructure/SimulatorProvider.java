package com.shipradar.ingest.infrastructure;

import com.shipradar.ingest.application.AisProvider;
import com.shipradar.ingest.application.AisSink;
import com.shipradar.ingest.application.DemoTimeline;
import com.shipradar.ingest.application.DemoTimeline.Trigger;
import com.shipradar.ingest.application.IngestProperties;
import com.shipradar.ingest.application.ProviderHealth;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Needs no network. Fills in recent history at the start, so all incidents are visible at once. */
@Component
class SimulatorProvider implements AisProvider {

    static final String ROUTES_FILE = "sim_routes.json";

    private static final Logger log = LoggerFactory.getLogger(SimulatorProvider.class);
    private static final int TICK_SECONDS = 4;

    private record RoutesFile(List<RouteEntry> routes) {
    }

    private record RouteEntry(String id, String origin, String destination, List<double[]> points) {
    }

    private final IngestProperties properties;
    private final JsonMapper json;
    private final DemoTimeline timeline;
    private ScheduledExecutorService executor;
    private volatile ProviderHealth health = new ProviderHealth(false, null, null);

    SimulatorProvider(IngestProperties properties, JsonMapper json, DemoTimeline timeline) {
        this.properties = properties;
        this.json = json;
        this.timeline = timeline;
    }

    @Override
    public String name() {
        return IngestProperties.SIMULATOR;
    }

    @Override
    public void start(AisSink sink) {
        Simulation simulation;
        try {
            simulation = new Simulation(readRoutes(Path.of(properties.dataDir(), ROUTES_FILE), json),
                    properties.simulator().speedup(), properties.simulator().seed(), story());
        } catch (JacksonException | IllegalArgumentException e) {
            log.error("The simulator cannot start", e);
            health = new ProviderHealth(false, e.getMessage(), Instant.now());
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("simulator").factory());
        executor.execute(() -> backfill(simulation, sink));
        executor.scheduleAtFixedRate(() -> tick(simulation, sink), TICK_SECONDS, TICK_SECONDS, TimeUnit.SECONDS);
        health = new ProviderHealth(true, null, null);
    }

    private Simulation.Story story() {
        return timeline.active() ? new Simulation.Story(timeline.at(Trigger.STRAIT_SLOWDOWN).orElseThrow(),
                timeline.at(Trigger.PORT_QUEUE).orElseThrow()) : null;
    }

    static Map<String, Simulation.Route> readRoutes(Path file, JsonMapper json) {
        Map<String, Simulation.Route> routes = new HashMap<>();
        for (RouteEntry route : json.readValue(file.toFile(), RoutesFile.class).routes()) {
            routes.put(route.id(),
                    new Simulation.Route(route.origin(), route.destination(), new SeaRoute(route.points())));
        }
        return routes;
    }

    private void backfill(Simulation simulation, AisSink sink) {
        Instant now = tickTime();
        sendVessels(simulation, sink, now);
        for (Instant at = now.minus(Simulation.HISTORY); at.isBefore(now); at = at.plus(Duration.ofMinutes(1))) {
            sendPositions(simulation, sink, at);
        }
    }

    private void tick(Simulation simulation, AisSink sink) {
        try {
            Instant now = tickTime();
            if (now.getEpochSecond() % 60 == 0) {
                sendVessels(simulation, sink, now);
            }
            sendPositions(simulation, sink, now);
        } catch (RuntimeException e) {
            // An exception would silently cancel all later ticks
            log.error("Simulator tick failed", e);
            health = new ProviderHealth(true, e.getMessage(), Instant.now());
        }
    }

    private static void sendPositions(Simulation simulation, AisSink sink, Instant at) {
        Simulation.FLEET.forEach(ship -> simulation.position(ship, at).ifPresent(sink::position));
    }

    private static void sendVessels(Simulation simulation, AisSink sink, Instant at) {
        Simulation.FLEET.forEach(ship -> sink.vessel(simulation.vessel(ship, at)));
    }

    /** Whole ticks only, so that a restart repeats the same timestamps and duplicates are skipped. */
    private static Instant tickTime() {
        long seconds = Instant.now().getEpochSecond();
        return Instant.ofEpochSecond(seconds - seconds % TICK_SECONDS);
    }

    @Override
    public void stop() {
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    @Override
    public ProviderHealth health() {
        return health;
    }
}
