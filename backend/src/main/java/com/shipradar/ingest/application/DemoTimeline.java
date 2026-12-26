package com.shipradar.ingest.application;

import com.shipradar.system.application.SystemProperties;
import jakarta.annotation.PreDestroy;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The story of the offline demo: made-up trouble at fixed minutes after the start, from {@value #FILE}. Only with
 * DEMO_MODE=offline and the simulator. Otherwise all incidents are there from the start.
 */
@Component
public class DemoTimeline {

    static final String FILE = "demo_timeline.json";

    /** Until the positions after a trigger are stored: they come every 4 seconds and are written every 2. */
    private static final Duration SETTLE = Duration.ofSeconds(8);

    private static final Logger log = LoggerFactory.getLogger(DemoTimeline.class);

    public enum Trigger {
        STRAIT_SLOWDOWN, PORT_QUEUE, CYCLONE
    }

    /** Published shortly after a trigger, so that signals and scores do not wait for their next turn. */
    public record Reached(Trigger trigger) {
    }

    record Script(String about, List<Event> events) {
    }

    record Event(int minute, Trigger trigger, String description) {
    }

    private final Map<Trigger, Integer> minutes;
    private final ApplicationEventPublisher publisher;
    private volatile Map<Trigger, Instant> times = Map.of();
    private Thread thread;

    DemoTimeline(IngestProperties ingest, SystemProperties system, JsonMapper json, ApplicationEventPublisher publisher) {
        this.publisher = publisher;
        this.minutes = system.offline() && ingest.providers().contains(IngestProperties.SIMULATOR)
                ? read(Path.of(ingest.dataDir(), FILE), json) : Map.of();
    }

    private static Map<Trigger, Integer> read(Path file, JsonMapper json) {
        try {
            Map<Trigger, Integer> minutes = new EnumMap<>(Trigger.class);
            for (Event event : json.readValue(file.toFile(), Script.class).events()) {
                if (event.minute() < 1 || minutes.put(event.trigger(), event.minute()) != null) {
                    throw new IllegalArgumentException("Every trigger needs one minute, from 1 on");
                }
            }
            if (minutes.size() != Trigger.values().length) {
                throw new IllegalArgumentException("Not every trigger has a minute");
            }
            return minutes;
        } catch (JacksonException | IllegalArgumentException | NullPointerException e) {
            log.error("No demo story, all incidents start at once: {} is not usable", file, e);
            return Map.of();
        }
    }

    /** Before the simulator starts, which needs the times. */
    @EventListener(ApplicationReadyEvent.class)
    @Order(Ordered.HIGHEST_PRECEDENCE)
    void start() {
        if (minutes.isEmpty()) {
            return;
        }
        begin(Instant.now());
        thread = Thread.ofVirtual().name("demo-timeline").start(this::play);
    }

    void begin(Instant start) {
        Map<Trigger, Instant> next = new EnumMap<>(Trigger.class);
        minutes.forEach((trigger, minute) -> next.put(trigger, start.plus(Duration.ofMinutes(minute))));
        times = next;
    }

    private void play() {
        try {
            for (Map.Entry<Trigger, Instant> next : times.entrySet().stream().sorted(Map.Entry.comparingByValue()).toList()) {
                Duration wait = Duration.between(Instant.now(), next.getValue().plus(SETTLE));
                Thread.sleep(wait.isNegative() ? Duration.ZERO : wait);
                log.info("Demo: {}", next.getKey());
                try {
                    publisher.publishEvent(new Reached(next.getKey()));
                } catch (RuntimeException e) {
                    log.error("Demo step {} failed", next.getKey(), e);
                }
            }
        } catch (InterruptedException e) {
            // The application stops
        }
    }

    @PreDestroy
    void stop() {
        if (thread != null) {
            thread.interrupt();
        }
    }

    /** Whether the incidents follow the story. */
    public boolean active() {
        return !times.isEmpty();
    }

    /** Empty without a story. */
    public Optional<Instant> at(Trigger trigger) {
        return Optional.ofNullable(times.get(trigger));
    }

    public boolean reached(Trigger trigger, Instant now) {
        return at(trigger).filter(time -> !time.isAfter(now)).isPresent();
    }
}
