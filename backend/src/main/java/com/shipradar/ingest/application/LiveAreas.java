package com.shipradar.ingest.application;

import com.shipradar.ingest.domain.Area;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

/** Where live ships are heard at the moment. The simulator leaves those areas to them. */
@Component
public class LiveAreas {

    /** With fewer live ships than this, an area also shows the simulated ones. */
    static final int ENOUGH = 10;

    /** After this time without an answer, an area counts as empty. */
    static final Duration FRESH = Duration.ofMinutes(10);

    private record Heard(int ships, Instant at) {
    }

    private final Map<Area, Heard> parts = new ConcurrentHashMap<>();
    private final CountDownLatch firstRound = new CountDownLatch(1);

    /** @param part an area, or a part of one with the same id */
    public void heard(Area part, int ships, Instant at) {
        parts.put(part, new Heard(ships, at));
    }

    /** Every area was asked once, or nobody is going to ask. */
    public void firstRoundDone() {
        firstRound.countDown();
    }

    public void awaitFirstRound(Duration atMost) throws InterruptedException {
        firstRound.await(atMost.toMillis(), TimeUnit.MILLISECONDS);
    }

    /** Whether enough live ships are heard in the area around this place. */
    public boolean busy(double lat, double lon, Instant now) {
        return Area.WATCHED.stream().filter(area -> area.contains(lat, lon)).anyMatch(area -> parts.entrySet().stream()
                .filter(e -> e.getKey().id().equals(area.id()) && e.getValue().at().isAfter(now.minus(FRESH)))
                .mapToInt(e -> e.getValue().ships()).sum() >= ENOUGH);
    }
}
