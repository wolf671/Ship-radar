package com.shipradar.ingest.infrastructure;

import com.shipradar.ingest.application.IngestProperties;
import com.shipradar.ingest.application.IngestService;
import com.shipradar.ingest.domain.VesselStatic;
import com.shipradar.vessel.application.VesselParticulars;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

@Component
class OpenWatersParticulars implements VesselParticulars {

    static final Duration KEEP = Duration.ofHours(24);
    static final Duration RETRY = Duration.ofMinutes(5);

    private static final Logger log = LoggerFactory.getLogger(OpenWatersParticulars.class);

    private final OpenWatersApi api;
    private final IngestService ingest;
    private final boolean active;
    /** When each ship may be asked for again. The data itself is in the database. */
    private final Map<Integer, Instant> next = new ConcurrentHashMap<>();

    OpenWatersParticulars(OpenWatersApi api, IngestService ingest, IngestProperties properties) {
        this.api = api;
        this.ingest = ingest;
        this.active = properties.providers().contains(IngestProperties.OPENWATERS) && api.problem().isEmpty();
    }

    @Override
    public boolean refresh(int mmsi) {
        Instant now = Instant.now();
        next.values().removeIf(now::isAfter);
        // Set before the request, so that a second click does not send another one
        if (!active || next.putIfAbsent(mmsi, now.plus(RETRY)) != null) {
            return false;
        }
        if (!api.take(false).isZero()) {
            next.remove(mmsi);
            return false;
        }
        try {
            JsonNode answer = api.vessel(mmsi);
            next.put(mmsi, now.plus(KEEP));
            Optional<VesselStatic> vessel = answer == null ? Optional.empty() : OpenWatersMessages.vessel(answer);
            vessel.ifPresent(ingest::saveNow);
            return vessel.isPresent();
        } catch (RuntimeException e) {
            log.warn("Open Waters: no particulars for one vessel: {}", e.getMessage());
            return false;
        }
    }
}
