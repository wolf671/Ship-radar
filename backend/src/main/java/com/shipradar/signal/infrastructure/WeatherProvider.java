package com.shipradar.signal.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.signal.application.SignalBatch;
import com.shipradar.signal.application.SignalProperties;
import com.shipradar.signal.application.SignalProvider;
import com.shipradar.signal.application.SignalSourceException;
import com.shipradar.signal.application.SignalStore;
import com.shipradar.signal.application.SignalStore.Cell;
import com.shipradar.signal.domain.Severity;
import com.shipradar.signal.domain.SignalEvent;
import com.shipradar.signal.domain.SignalType;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Waves and wind of the next 24 hours from Open-Meteo, per 1-degree cell with vessels or ports.
 *
 * <p>Each location counts as one call, so 150 cells, 2 services and 24 runs make 7,200 of the 10,000 free calls a day.
 */
@Component
class WeatherProvider implements SignalProvider {

    private static final int MAX_CELLS = 150;
    private static final int CELLS_PER_REQUEST = 50;
    private static final Duration PERIOD = Duration.ofHours(24);
    /** Survives two failed runs. */
    private static final Duration VALID = Duration.ofHours(3);

    private final SignalHttp http;
    private final SignalStore store;
    private final SignalProperties.Weather urls;

    WeatherProvider(SignalHttp http, SignalStore store, SignalProperties properties) {
        this.http = http;
        this.store = store;
        this.urls = properties.weather();
    }

    @Override
    public String name() {
        return "open-meteo";
    }

    @Override
    public Duration interval() {
        return Duration.ofHours(1);
    }

    @Override
    public SignalBatch fetch(Instant now) {
        List<Cell> cells = store.cells(MAX_CELLS);
        List<SignalEvent> events = new ArrayList<>();
        for (int from = 0; from < cells.size(); from += CELLS_PER_REQUEST) {
            List<Cell> part = cells.subList(from, Math.min(from + CELLS_PER_REQUEST, cells.size()));
            JsonNode marine = http.get(urls.marineUrl(), parameters(part, Map.of(
                    "hourly", "wave_height,wave_period,swell_wave_height,ocean_current_velocity")));
            JsonNode wind = http.get(urls.windUrl(), parameters(part, Map.of(
                    "hourly", "wind_speed_10m", "wind_speed_unit", "ms")));
            events.addAll(parse(part, marine, wind, now, DataOrigin.LIVE_OTHER));
        }
        return new SignalBatch(events, List.of(), true);
    }

    private static Map<String, Object> parameters(List<Cell> cells, Map<String, Object> more) {
        Map<String, Object> parameters = new LinkedHashMap<>(more);
        parameters.put("latitude", cells.stream().map(c -> "" + c.lat()).collect(Collectors.joining(",")));
        parameters.put("longitude", cells.stream().map(c -> "" + c.lon()).collect(Collectors.joining(",")));
        parameters.put("forecast_days", 2);
        // Without this, points near the coast often have no waves
        parameters.put("cell_selection", "sea");
        return parameters;
    }

    @Override
    public SignalBatch read(JsonNode fixture, Instant recordedAt) {
        List<Cell> cells = fixture.path("cells").valueStream()
                .map(c -> new Cell(c.path("lat").asDouble(), c.path("lon").asDouble(),
                        c.path("locode").asStringOpt().orElse(null)))
                .toList();
        return new SignalBatch(parse(cells, fixture.path("marine"), fixture.path("wind"), recordedAt,
                DataOrigin.REPLAY), List.of(), true);
    }

    /** Cells without waves, such as lakes, are left out. */
    static List<SignalEvent> parse(List<Cell> cells, JsonNode marine, JsonNode wind, Instant now, DataOrigin origin) {
        List<JsonNode> seas = places(marine);
        List<JsonNode> winds = places(wind);
        if (seas.size() != cells.size() || winds.size() != cells.size()) {
            throw new SignalSourceException("open-meteo.com sent weather for a different number of places", false);
        }
        List<SignalEvent> events = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) {
            Cell cell = cells.get(i);
            Double waves = highest(seas.get(i), "wave_height", now);
            if (waves == null) {
                continue;
            }
            Double windSpeed = highest(winds.get(i), "wind_speed_10m", now);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("waveHeightM", waves);
            payload.put("wavePeriodS", highest(seas.get(i), "wave_period", now));
            payload.put("swellHeightM", highest(seas.get(i), "swell_wave_height", now));
            payload.put("currentKmh", highest(seas.get(i), "ocean_current_velocity", now));
            payload.put("windMs", windSpeed);
            String title = String.format(Locale.ROOT, "Waves up to %.1f m", waves)
                    + (windSpeed == null ? "" : String.format(Locale.ROOT, ", wind up to %.0f m/s", windSpeed));
            events.add(new SignalEvent(SignalType.WEATHER,
                    "%d:%d".formatted((int) Math.floor(cell.lat()), (int) Math.floor(cell.lon())),
                    Severity.weather(waves), title, cell.lat(), cell.lon(), cell.locode(), null, now,
                    now.plus(VALID), payload, origin));
        }
        return events;
    }

    /** One place comes as an object, several as an array. */
    private static List<JsonNode> places(JsonNode answer) {
        return answer.isArray() ? answer.valueStream().toList() : List.of(answer);
    }

    /** The highest value of the next 24 hours, or null. */
    private static Double highest(JsonNode place, String variable, Instant now) {
        JsonNode times = place.path("hourly").path("time");
        JsonNode values = place.path("hourly").path(variable);
        Double highest = null;
        for (int i = 0; i < times.size(); i++) {
            Instant time = LocalDateTime.parse(times.get(i).asString()).toInstant(ZoneOffset.UTC);
            JsonNode value = values.path(i);
            boolean inPeriod = time.isAfter(now.minus(Duration.ofHours(1))) && !time.isAfter(now.plus(PERIOD));
            if (inPeriod && value.isNumber() && (highest == null || value.asDouble() > highest)) {
                highest = value.asDouble();
            }
        }
        return highest;
    }
}
