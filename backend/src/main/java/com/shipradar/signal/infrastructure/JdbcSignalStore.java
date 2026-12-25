package com.shipradar.signal.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.common.infrastructure.Rows;
import com.shipradar.language.api.LanguageProvider;
import com.shipradar.signal.application.SignalBatch;
import com.shipradar.signal.application.SignalBatch.PortDay;
import com.shipradar.signal.application.SignalStore;
import com.shipradar.signal.domain.SignalEvent;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcSignalStore implements SignalStore {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    JdbcSignalStore(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public List<Place> ports() {
        return places("SELECT locode AS id, name, portwatch_id FROM port ORDER BY locode");
    }

    @Override
    public List<Place> chokepoints() {
        return places("SELECT id, name, portwatch_id FROM chokepoint ORDER BY id");
    }

    private List<Place> places(String sql) {
        return jdbc.sql(sql).query((rs, row) ->
                new Place(rs.getString("id"), rs.getString("name"), rs.getString("portwatch_id"))).list();
    }

    @Override
    public List<Cell> cells(int limit) {
        return jdbc.sql("""
                SELECT coalesce(p.lat, v.south + 0.5) AS lat, coalesce(p.lon, v.west + 0.5) AS lon, p.locode
                FROM (SELECT DISTINCT ON (floor(lat), floor(lon)) floor(lat) AS south, floor(lon) AS west, lat, lon, locode
                      FROM port ORDER BY floor(lat), floor(lon), locode) p
                FULL JOIN (SELECT floor(lat) AS south, floor(lon) AS west, count(*) AS vessels
                           FROM v_vessel_latest GROUP BY 1, 2) v USING (south, west)
                ORDER BY p.locode IS NULL, v.vessels DESC NULLS LAST, 1, 2 LIMIT ?
                """).param(limit)
                .query((rs, row) -> new Cell(rs.getDouble("lat"), rs.getDouble("lon"), rs.getString("locode"))).list();
    }

    @Override
    public List<Waiting> waiting() {
        return jdbc.sql("""
                SELECT w.*, (SELECT percentile_cont(0.9) WITHIN GROUP (ORDER BY d.vessels_waiting)
                             FROM port_congestion_daily d
                             WHERE d.port_locode = w.locode AND d.vessels_waiting IS NOT NULL
                               AND d.data_origin = ANY (w.origins) AND d.day BETWEEN current_date - 7 AND current_date - 1
                            ) AS usual
                FROM (SELECT p.locode, p.name, array_agg(DISTINCT l.position_origin) AS origins,
                             count(*) FILTER (WHERE l.sog < 0.5 AND EXISTS (
                                 SELECT FROM anchorage a WHERE a.port_locode = p.locode AND ST_Covers(a.geom, l.geom)
                             )) AS vessels
                      FROM port p JOIN v_vessel_latest l ON ST_DWithin(p.geom, l.geom, 50000)
                      WHERE EXISTS (SELECT FROM anchorage a WHERE a.port_locode = p.locode)
                      GROUP BY p.locode, p.name) w
                ORDER BY w.locode
                """)
                .query((rs, row) -> new Waiting(rs.getString("locode"), rs.getString("name"), rs.getInt("vessels"),
                        rs.getObject("usual", Double.class),
                        DataOrigin.leastReal(Arrays.stream((String[]) rs.getArray("origins").getArray())
                                .map(DataOrigin::valueOf).toList())))
                .list();
    }

    @Override
    public Map<String, NewsTag> llmTags(String source, List<String> externalIds) {
        if (externalIds.isEmpty()) {
            return Map.of();
        }
        return jdbc.sql("""
                SELECT external_id, severity, related_locode, related_chokepoint,
                       (payload -> 'tags' ->> 'relevant')::boolean AS relevant, payload -> 'tags' ->> 'category' AS category
                FROM signal_event
                WHERE source = :source AND external_id IN (:ids) AND payload -> 'tags' ->> 'provider' = 'anthropic'
                """).param("source", source).param("ids", externalIds)
                .query((rs, row) -> Map.entry(rs.getString("external_id"), new NewsTag(rs.getDouble("severity"),
                        rs.getString("related_locode"), rs.getString("related_chokepoint"), rs.getBoolean("relevant"),
                        rs.getString("category"), LanguageProvider.ANTHROPIC)))
                .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    @Override
    public void save(String source, SignalBatch batch, Instant now) {
        batch.events().forEach(event -> save(source, event));
        batch.portDays().forEach(day -> save(source, day));
        endOthers(source, batch, now);
    }

    /** Unknown ports and chokepoints become null, as in a database without the demo data. */
    private void save(String source, SignalEvent event) {
        jdbc.sql("""
                INSERT INTO signal_event (type, source, external_id, severity, title, lat, lon, related_locode,
                                          related_chokepoint, valid_from, valid_to, payload, data_origin)
                SELECT :type, :source, :externalId, :severity, :title, coalesce(:lat::double precision, c.lat, p.lat),
                       coalesce(:lon::double precision, c.lon, p.lon), p.locode, c.id, :from, :to, :payload::jsonb, :origin
                FROM (SELECT) one LEFT JOIN port p ON p.locode = :locode LEFT JOIN chokepoint c ON c.id = :chokepoint
                ON CONFLICT (source, external_id) DO UPDATE SET severity = EXCLUDED.severity, title = EXCLUDED.title,
                    lat = EXCLUDED.lat, lon = EXCLUDED.lon, related_locode = EXCLUDED.related_locode,
                    related_chokepoint = EXCLUDED.related_chokepoint, valid_from = EXCLUDED.valid_from,
                    valid_to = EXCLUDED.valid_to, payload = EXCLUDED.payload, data_origin = EXCLUDED.data_origin
                """)
                .param("type", event.type().name()).param("source", source).param("externalId", event.externalId())
                .param("severity", event.severity()).param("title", event.title()).param("lat", event.lat())
                .param("lon", event.lon()).param("locode", event.locode()).param("chokepoint", event.chokepoint())
                .param("from", event.validFrom().atOffset(ZoneOffset.UTC))
                .param("to", event.validTo().atOffset(ZoneOffset.UTC))
                .param("payload", json.writeValueAsString(event.payload())).param("origin", event.origin().name())
                .update();
    }

    /** Keeps the highest count of the day, unless the origin changed: real and simulated counts do not mix. */
    private void save(String source, PortDay day) {
        jdbc.sql("""
                INSERT INTO port_congestion_daily AS d (port_locode, day, vessels_waiting, portwatch_calls, source, data_origin)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (port_locode, day, source) DO UPDATE SET
                    vessels_waiting = CASE WHEN d.data_origin = EXCLUDED.data_origin
                        THEN greatest(d.vessels_waiting, EXCLUDED.vessels_waiting) ELSE EXCLUDED.vessels_waiting END,
                    portwatch_calls = EXCLUDED.portwatch_calls, data_origin = EXCLUDED.data_origin
                """).params(Arrays.asList(day.locode(), day.day(), day.vesselsWaiting(), day.portwatchCalls(), source,
                        day.origin().name())).update();
    }

    /** Ends what a complete answer no longer contains, and in any case what came from the other mode (live or fixture). */
    private void endOthers(String source, SignalBatch batch, Instant now) {
        // NOT IN needs at least one value
        List<String> keep = new ArrayList<>(List.of(""));
        batch.events().forEach(e -> keep.add(batch.complete() ? e.externalId() : e.origin().name()));
        if (!batch.complete() && batch.events().isEmpty()) {
            return;
        }
        jdbc.sql("UPDATE signal_event SET valid_to = greatest(valid_from, :now) WHERE source = :source"
                        + " AND (valid_to IS NULL OR valid_to > :now) AND "
                        + (batch.complete() ? "external_id" : "data_origin") + " NOT IN (:keep)")
                .param("now", now.atOffset(ZoneOffset.UTC)).param("source", source).param("keep", keep).update();
    }

    @Override
    public Optional<Instant> lastLiveSuccess(String source) {
        return jdbc.sql("""
                SELECT last_success_at FROM data_source_status s
                WHERE source = ? AND last_success_at IS NOT NULL
                  AND NOT EXISTS (SELECT FROM signal_event e WHERE e.source = s.source AND e.data_origin <> 'LIVE_OTHER'
                                                               AND (e.valid_to IS NULL OR e.valid_to > now()))
                """).param(source).query((rs, row) -> Rows.instant(rs, "last_success_at")).optional();
    }
}
