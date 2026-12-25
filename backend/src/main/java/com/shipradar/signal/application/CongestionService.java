package com.shipradar.signal.application;

import com.shipradar.signal.application.SignalBatch.PortDay;
import com.shipradar.signal.application.SignalStore.Waiting;
import com.shipradar.signal.domain.Severity;
import com.shipradar.signal.domain.SignalEvent;
import com.shipradar.signal.domain.SignalType;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Counts waiting vessels in our own AIS data. The result is as real as that data. */
@Service
class CongestionService {

    static final String SOURCE = "ais";
    static final Duration INTERVAL = Duration.ofMinutes(10);

    private final SignalStore store;

    CongestionService(SignalStore store) {
        this.store = store;
    }

    SignalBatch measure() {
        Instant now = Instant.now();
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        List<Waiting> ports = store.waiting();
        return new SignalBatch(
                ports.stream().map(port -> event(port, now, today)).toList(),
                ports.stream().map(p -> new PortDay(p.locode(), today, p.vessels(), null, p.origin())).toList(),
                true);
    }

    private static SignalEvent event(Waiting port, Instant now, LocalDate today) {
        String title = "%s: %d %s waiting".formatted(port.portName(), port.vessels(),
                port.vessels() == 1 ? "vessel" : "vessels");
        Map<String, Object> payload = new HashMap<>(Map.of("waiting", port.vessels()));
        if (port.usual() != null) {
            payload.put("usual", port.usual());
        }
        return new SignalEvent(SignalType.CONGESTION, port.locode() + ":" + today,
                Severity.congestion(port.vessels(), port.usual()), title, null, null, port.locode(), null, now,
                now.plus(INTERVAL.multipliedBy(3)), payload, port.origin());
    }
}
