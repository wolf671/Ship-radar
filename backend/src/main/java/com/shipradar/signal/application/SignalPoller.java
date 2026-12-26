package com.shipradar.signal.application;

import com.shipradar.audit.application.Actor;
import com.shipradar.ingest.application.DemoTimeline;
import com.shipradar.system.application.DataSourceStatusPort;
import com.shipradar.system.application.SystemProperties;
import jakarta.annotation.PreDestroy;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs every source on its own thread, so a slow one delays nothing else. Offline it reads the fixtures and contacts
 * nobody.
 */
@Service
class SignalPoller {

    private static final Logger log = LoggerFactory.getLogger(SignalPoller.class);
    private static final String ACTOR = "signals";
    /** Gives AIS ingest time to store the first positions. */
    private static final Duration START_DELAY = Duration.ofSeconds(15);
    private static final Duration MAX_WAIT_AFTER_ERROR = Duration.ofMinutes(15);

    private final List<SignalProvider> providers;
    private final CongestionService congestion;
    private final SimulatedIncidents incidents;
    private final SignalStore store;
    private final NewsTagger tagger;
    private final DataSourceStatusPort status;
    private final TransactionTemplate transaction;
    private final SignalProperties properties;
    private final boolean offline;
    private final JsonMapper json;
    private final List<Thread> threads = new ArrayList<>();
    private volatile boolean stopping;

    SignalPoller(List<SignalProvider> providers, CongestionService congestion, SimulatedIncidents incidents,
            SignalStore store, NewsTagger tagger, DataSourceStatusPort status, TransactionTemplate transaction,
            SignalProperties properties, SystemProperties system, JsonMapper json) {
        this.providers = providers;
        this.congestion = congestion;
        this.incidents = incidents;
        this.store = store;
        this.tagger = tagger;
        this.status = status;
        this.transaction = transaction;
        this.properties = properties;
        this.offline = system.offline();
        this.json = json;
    }

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        if (!properties.enabled()) {
            return;
        }
        log.info("Signals come from {}", offline ? "fixtures, because DEMO_MODE is offline" : "their live sources");
        for (SignalProvider provider : providers) {
            startThread(provider.name(), provider.interval(), !offline, () -> batch(provider));
        }
        startThread(CongestionService.SOURCE, CongestionService.INTERVAL, false, congestion::measure);
        if (incidents.active()) {
            startThread(SimulatedIncidents.SOURCE, SimulatedIncidents.INTERVAL, false, incidents::create);
        }
    }

    /** Before the scores, which use the result. */
    @EventListener
    @Order(1)
    void onDemo(DemoTimeline.Reached event) {
        run(CongestionService.SOURCE, congestion::measure);
        run(SimulatedIncidents.SOURCE, incidents::create);
    }

    @PreDestroy
    void stop() {
        stopping = true;
        threads.forEach(Thread::interrupt);
    }

    private void startThread(String name, Duration interval, boolean keepInterval, Callable<SignalBatch> source) {
        threads.add(Thread.ofVirtual().name("signal-" + name).start(() -> {
            try {
                Thread.sleep(START_DELAY);
                if (keepInterval) {
                    Thread.sleep(untilDue(name, interval));
                }
                while (!stopping) {
                    boolean ok = run(name, source);
                    Thread.sleep(ok || interval.compareTo(MAX_WAIT_AFTER_ERROR) < 0 ? interval : MAX_WAIT_AFTER_ERROR);
                }
            } catch (InterruptedException e) {
                // The application stops
            }
        }));
    }

    /** Restarting the application must not use up the limits of a source. */
    private Duration untilDue(String name, Duration interval) {
        try {
            Duration wait = store.lastLiveSuccess(name)
                    .map(last -> Duration.between(Instant.now(), last.plus(interval))).orElse(Duration.ZERO);
            return wait.isNegative() ? Duration.ZERO : wait;
        } catch (RuntimeException e) {
            log.warn("Cannot read the last run of {}: {}", name, e.getMessage());
            return Duration.ZERO;
        }
    }

    boolean run(String name, Callable<SignalBatch> source) {
        try {
            SignalBatch batch = source.call();
            Actor.runAs(ACTOR, () -> transaction.executeWithoutResult(tx -> {
                store.save(name, batch, Instant.now());
                status.recordSuccess(name, batch.events().size());
            }));
            log.info("Signals from {}: {}", name, batch.events().size());
            return true;
        } catch (Exception e) {
            if (!stopping) {
                recordError(name, e);
            }
            return false;
        }
    }

    private void recordError(String name, Exception e) {
        if (e instanceof SignalSourceException) {
            log.warn("Signals from {} failed: {}", name, e.getMessage());
        } else {
            log.error("Signals from {} failed", name, e);
        }
        try {
            // Details of unexpected errors stay in the log
            status.recordError(name, e instanceof SignalSourceException ? e.getMessage() : "Unexpected error",
                    Instant.now());
        } catch (RuntimeException database) {
            log.warn("Cannot store the error of {}: {}", name, database.getMessage());
        }
    }

    SignalBatch batch(SignalProvider provider) {
        return tagger.tag(provider.name(), offline ? fixture(provider, Instant.now()) : provider.fetch(Instant.now()));
    }

    /** Recorded events, with their times moved to the present. */
    private SignalBatch fixture(SignalProvider provider, Instant now) {
        JsonNode fixture = json.readTree(Path.of(properties.fixtureDir(), provider.name() + ".json").toFile());
        Instant recordedAt = Instant.parse(fixture.path("recordedAt").asString());
        return provider.read(fixture, recordedAt).shifted(Duration.between(recordedAt, now));
    }
}
