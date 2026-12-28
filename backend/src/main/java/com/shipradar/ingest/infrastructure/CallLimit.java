package com.shipradar.ingest.infrastructure;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Keeps to the limits of Open Waters AIS per address: 120 calls a minute, of which 20 for areas, or 60 with a token. A
 * client that keeps calling after HTTP 429 gets locked out for longer each time, so nothing may pass while blocked.
 */
final class CallLimit {

    static final int CALLS = 120;

    /** One second more than the minute that the server counts, because its clock is not ours. */
    static final Duration WINDOW = Duration.ofSeconds(61);

    private final int areaCalls;
    private final Deque<Instant> all = new ArrayDeque<>();
    private final Deque<Instant> areas = new ArrayDeque<>();
    private Instant blockedUntil = Instant.MIN;

    CallLimit(int areaCalls) {
        this.areaCalls = areaCalls;
    }

    /** Counts the call and returns zero, or returns how long to wait before asking again. */
    synchronized Duration take(boolean area, Instant now) {
        if (now.isBefore(blockedUntil)) {
            return Duration.between(now, blockedUntil);
        }
        Duration wait = wait(all, CALLS, now);
        if (area) {
            Duration forAreas = wait(areas, areaCalls, now);
            wait = forAreas.compareTo(wait) > 0 ? forAreas : wait;
        }
        if (wait.isZero()) {
            all.add(now);
            if (area) {
                areas.add(now);
            }
        }
        return wait;
    }

    private static Duration wait(Deque<Instant> calls, int limit, Instant now) {
        while (!calls.isEmpty() && !calls.peekFirst().plus(WINDOW).isAfter(now)) {
            calls.removeFirst();
        }
        return calls.size() < limit ? Duration.ZERO : Duration.between(now, calls.peekFirst().plus(WINDOW));
    }

    synchronized void block(Duration time, Instant now) {
        Instant until = now.plus(time);
        blockedUntil = until.isAfter(blockedUntil) ? until : blockedUntil;
    }
}
