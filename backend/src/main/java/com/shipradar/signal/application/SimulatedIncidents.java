package com.shipradar.signal.application;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.ingest.application.DemoTimeline;
import com.shipradar.ingest.application.DemoTimeline.Trigger;
import com.shipradar.ingest.application.IngestProperties;
import com.shipradar.signal.domain.Severity;
import com.shipradar.signal.domain.SignalEvent;
import com.shipradar.signal.domain.SignalType;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Made-up trouble at the two places where the simulated vessels have incidents, so that a demo shows higher risks on a
 * calm day too. Only while the simulator runs, marked as SIMULATED, and it counts only for simulated vessels.
 */
@Component
class SimulatedIncidents {

    static final String SOURCE = "simulated-incidents";
    static final Duration INTERVAL = Duration.ofMinutes(10);

    private static final String STRAIT = "bab_el_mandeb";

    private final boolean active;
    private final DemoTimeline timeline;

    SimulatedIncidents(IngestProperties ingest, DemoTimeline timeline) {
        this.timeline = timeline;
        this.active = ingest.providers().contains(IngestProperties.SIMULATOR);
    }

    boolean active() {
        return active;
    }

    SignalBatch create() {
        Instant now = Instant.now();
        List<SignalEvent> events = new ArrayList<>();
        if (!timeline.active()) {
            events.addAll(strait(now));
            events.addAll(port(now));
        }
        if (timeline.reached(Trigger.STRAIT_SLOWDOWN, now)) {
            events.addAll(strait(now));
        }
        if (timeline.reached(Trigger.CYCLONE, now)) {
            events.addAll(colombo(now));
        }
        return new SignalBatch(events, List.of(), true);
    }

    private static List<SignalEvent> strait(Instant now) {
        return List.of(
                storm("strait-storm", "Bab el-Mandeb", 12.7, 43.3, 6.5, 24, now),
                event(SignalType.DISASTER, "strait-cyclone", Severity.disaster("Red"),
                        "Tropical cyclone near Bab el-Mandeb", 12.7, 43.3, null, null, Map.of(), now),
                event(SignalType.CHOKEPOINT, "strait-closure", 1, "Bab el-Mandeb closed by the storm", null, null,
                        null, STRAIT, Map.of(), now),
                event(SignalType.NEWS, "strait-news", 1, "Shipping companies avoid Bab el-Mandeb after storm", null,
                        null, null, STRAIT, Map.of(), now));
    }

    private static List<SignalEvent> port(Instant now) {
        return List.of(
                storm("port-storm", "Nhava Sheva", 18.85, 72.75, 6, 22, now),
                event(SignalType.DISASTER, "port-cyclone", Severity.disaster("Orange"),
                        "Tropical storm near Nhava Sheva", 18.85, 72.75, null, null, Map.of(), now));
    }

    private static List<SignalEvent> colombo(Instant now) {
        return List.of(
                storm("colombo-storm", "Colombo", 6.5, 79.2, 7.5, 30, now),
                event(SignalType.DISASTER, "colombo-cyclone", Severity.disaster("Red"),
                        "Tropical cyclone near Colombo", 6.5, 79.2, null, null, Map.of(), now));
    }

    private static SignalEvent storm(String id, String place, double lat, double lon, double waves, double wind,
            Instant now) {
        return event(SignalType.WEATHER, id, Severity.weather(waves),
                String.format(Locale.ROOT, "Storm near %s: waves up to %.1f m, wind up to %.0f m/s", place, waves, wind),
                lat, lon, null, null, Map.of("waveHeightM", waves, "windMs", wind), now);
    }

    private static SignalEvent event(SignalType type, String id, double severity, String title, Double lat, Double lon,
            String locode, String chokepoint, Map<String, Object> payload, Instant now) {
        return new SignalEvent(type, id, severity, "[Simulated] " + title, lat, lon, locode, chokepoint, now,
                now.plus(INTERVAL.multipliedBy(3)), payload, DataOrigin.SIMULATED);
    }
}
