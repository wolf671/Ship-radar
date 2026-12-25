package com.shipradar.risk.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.common.infrastructure.Rows;
import com.shipradar.ingest.application.IngestProperties;
import com.shipradar.risk.application.FeatureBuilder;
import com.shipradar.risk.domain.VesselFeatures;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Builds the features of all active vessels with one query.
 *
 * <p>Simulated vessels cover {@code speedup} times the distance they report, so distances are divided by it. That makes
 * the time to the destination fit the ETA they report, which counts the faster movement.
 * Simulated signals count only for simulated vessels.
 */
@Repository
class JdbcFeatureBuilder implements FeatureBuilder {

    private static final String SQL = """
            WITH active AS MATERIALIZED (
                SELECT l.mmsi, l.ts, l.lat, l.lon, l.sog, l.cog, l.nav_status, l.ship_type, l.length_m, l.draught_m, l.geom,
                       l.position_origin, y.dest_locode, coalesce(y.reported_eta, l.reported_eta) AS reported_eta,
                       CASE WHEN l.position_origin = 'SIMULATED' THEN :speedup ELSE 1 END * 1852.0 AS metres_per_nm
                FROM v_vessel_latest l LEFT JOIN LATERAL (
                    SELECT dest_locode, reported_eta FROM voyage
                    WHERE mmsi = l.mmsi AND status = 'UNDERWAY' ORDER BY started_at DESC NULLS LAST LIMIT 1) y ON true
                WHERE l.ts > now() - interval '10 minutes'
            ),
            -- The rest of the nearest lane to the destination, or a straight line for vessels far from all lanes
            route AS MATERIALIZED (
                SELECT a.mmsi, coalesce(lane.rest, ST_MakeLine(a.geom::geometry, p.geom::geometry)::geography) AS line,
                       coalesce(lane.metres_to_lane, 0) AS metres_to_lane
                FROM active a JOIN port p ON p.locode = a.dest_locode LEFT JOIN LATERAL (
                    SELECT ST_LineSubstring(r.geom::geometry, ST_LineLocatePoint(r.geom::geometry, a.geom::geometry), 1)
                               ::geography AS rest, ST_Distance(r.geom, a.geom) AS metres_to_lane
                    FROM sea_route r WHERE r.dest_locode = a.dest_locode AND ST_DWithin(r.geom, a.geom, 185200)
                    ORDER BY 2 LIMIT 1) lane ON true
            ),
            -- Forest fires and droughts do not concern ships
            signal AS MATERIALIZED (
                SELECT * FROM signal_event
                WHERE coalesce(valid_from, created_at) <= now() AND (valid_to IS NULL OR valid_to > now())
                  AND NOT (source = 'gdacs' AND external_id ~ '^(WF|DR):')
            ),
            -- The weather covers 24 hours, so it counts only around the vessel and not along the route
            nearby AS (
                SELECT a.mmsi, max((s.payload ->> 'waveHeightM')::float8) FILTER (WHERE s.type = 'WEATHER') AS wave_height_m,
                       max((s.payload ->> 'windMs')::float8) FILTER (WHERE s.type = 'WEATHER') AS wind_speed_ms,
                       max(s.severity) FILTER (WHERE s.type = 'CHOKEPOINT') AS chokepoint_idx,
                       (array_agg(c.name ORDER BY s.severity DESC, c.name) FILTER (WHERE s.type = 'CHOKEPOINT'))[1]
                           AS chokepoint_name,
                       max(s.severity) FILTER (WHERE s.type = 'NEWS') AS news_idx,
                       max(s.severity) FILTER (WHERE s.type = 'DISASTER') AS disaster_idx,
                       array_agg(DISTINCT s.data_origin) AS origins
                FROM active a LEFT JOIN route r USING (mmsi)
                JOIN signal s ON s.type <> 'CONGESTION' AND (s.data_origin <> 'SIMULATED' OR a.position_origin = 'SIMULATED')
                    AND (ST_DWithin(s.geom, a.geom, 300000) OR (s.type <> 'WEATHER' AND ST_DWithin(s.geom, r.line, 300000)))
                LEFT JOIN chokepoint c ON c.id = s.related_chokepoint
                GROUP BY a.mmsi
            ),
            -- One position per minute: vessels report between every 2 seconds and every 3 minutes
            minutes AS MATERIALIZED (
                SELECT DISTINCT ON (p.mmsi, date_trunc('minute', p.ts)) p.mmsi, p.ts, p.sog, p.cog, p.geom
                FROM active a JOIN vessel_position p ON p.mmsi = a.mmsi AND p.ts > a.ts - interval '6 hours' AND p.ts <= a.ts
                ORDER BY p.mmsi, date_trunc('minute', p.ts), p.ts
            ),
            steps AS MATERIALIZED (
                SELECT m.mmsi, m.ts, row_number() OVER newest AS age, abs(m.sog - lag(m.sog) OVER w) AS speed_delta,
                       CASE WHEN m.sog >= 1 AND lag(m.sog) OVER w >= 1
                            THEN abs(mod((m.cog - lag(m.cog) OVER w + 540)::numeric, 360) - 180) END AS course_delta,
                       extract(epoch FROM m.ts - lag(m.ts) OVER w)::float8 / 60 AS gap,
                       ST_Distance(m.geom, lag(m.geom) OVER w) / a.metres_per_nm AS nm,
                       greatest(m.sog, lag(m.sog) OVER w) AS top_sog,
                       ST_Distance(m.geom, a.geom) / a.metres_per_nm AS nm_from_now
                FROM minutes m JOIN active a USING (mmsi)
                WINDOW w AS (PARTITION BY m.mmsi ORDER BY m.ts), newest AS (PARTITION BY m.mmsi ORDER BY m.ts DESC)
            ),
            movement AS (
                SELECT s.mmsi, max(s.gap) FILTER (WHERE s.ts > a.ts - interval '3 hours') AS gap_minutes,
                       max(s.nm / s.gap * 60) FILTER (WHERE s.ts > a.ts - interval '3 hours' AND s.gap >= 0.5) AS implied_speed_kn,
                       CASE WHEN min(s.ts) <= a.ts - interval '3 hours'
                            THEN max(s.nm_from_now) FILTER (WHERE s.ts > a.ts - interval '3 hours') END AS radius_nm_3h
                FROM steps s JOIN active a USING (mmsi) GROUP BY s.mmsi, a.ts
            ),
            -- Means of 5 minutes first, so that minutes with a report do not outweigh those without
            speed AS (
                SELECT b.mmsi, avg(b.sog) AS sog_mean_6h, stddev_pop(b.sog) AS sog_std_6h,
                       avg(b.sog) FILTER (WHERE b.bin > a.ts - interval '3 hours') AS sog_mean_3h
                FROM (SELECT mmsi, date_bin('5 minutes', ts, 'epoch') AS bin, avg(sog) AS sog FROM minutes GROUP BY 1, 2) b
                JOIN active a USING (mmsi) GROUP BY b.mmsi
            )
            SELECT a.*, extract(epoch FROM a.reported_eta - a.ts)::float8 / 3600 AS reported_eta_hours,
                   (ST_Length(r.line) + r.metres_to_lane) / a.metres_per_nm AS remaining_nm,
                   speed.sog_mean_6h, speed.sog_std_6h, speed.sog_mean_3h,
                   CASE WHEN speed.sog_mean_6h >= 2 THEN 1 - a.sog / speed.sog_mean_6h END AS sog_drop_ratio,
                   queue.severity AS congestion_idx, queue.related_locode AS congestion_locode, queue.vessels_waiting,
                   queue.vessels_usual, queue.data_origin AS congestion_origin,
                   n.wave_height_m, n.wind_speed_ms, n.chokepoint_idx, n.chokepoint_name, n.news_idx, n.disaster_idx, n.origins,
                   m.gap_minutes, m.implied_speed_kn, m.radius_nm_3h, draught.change AS draught_change_m,
                   coalesce(step.speed_delta, 0) AS step_speed, coalesce(step.course_delta, 0)::float8 AS step_course,
                   step.gap AS step_gap,
                   greatest(step.nm - coalesce(step.top_sog, 0) * step.gap / 60, 0) AS step_jump
            FROM active a
            LEFT JOIN route r USING (mmsi) LEFT JOIN nearby n USING (mmsi) LEFT JOIN movement m USING (mmsi)
            LEFT JOIN speed USING (mmsi) LEFT JOIN steps step ON step.mmsi = a.mmsi AND step.age = 1
            -- The queue at the destination. Without one, that of the port where the vessel lies
            LEFT JOIN LATERAL (
                SELECT s.severity, s.related_locode, s.data_origin, (s.payload ->> 'waiting')::int AS vessels_waiting,
                       (s.payload ->> 'usual')::float8 AS vessels_usual
                FROM signal s JOIN port p ON p.locode = s.related_locode
                WHERE s.type = 'CONGESTION' AND (s.data_origin <> 'SIMULATED' OR a.position_origin = 'SIMULATED')
                  AND CASE WHEN a.dest_locode IS NULL THEN a.sog < 1 AND ST_DWithin(p.geom, a.geom, 50000)
                           ELSE p.locode = a.dest_locode END
                ORDER BY ST_Distance(p.geom, a.geom) LIMIT 1) queue ON true
            LEFT JOIN LATERAL (
                SELECT max(abs((new_data ->> 'draught_m')::float8 - (old_data ->> 'draught_m')::float8)) AS change
                FROM audit_log
                WHERE table_name = 'vessel' AND row_pk = a.mmsi::text AND changed_at > now() - interval '24 hours'
                  AND operation = 'U' AND 'draught_m' = ANY (changed_fields)) draught ON true
            ORDER BY a.mmsi
            """;

    private final JdbcClient jdbc;
    private final int speedup;

    JdbcFeatureBuilder(JdbcClient jdbc, IngestProperties ingest) {
        this.jdbc = jdbc;
        this.speedup = ingest.simulator().speedup();
    }

    @Override
    public List<Candidate> candidates() {
        return jdbc.sql(SQL).param("speedup", speedup).query((rs, row) -> candidate(rs)).list();
    }

    private static Candidate candidate(ResultSet rs) throws SQLException {
        Double gap = number(rs, "step_gap");
        VesselFeatures features = new VesselFeatures(rs.getInt("mmsi"), Rows.instant(rs, "ts"), rs.getDouble("lat"),
                rs.getDouble("lon"), number(rs, "sog"), number(rs, "cog"), integer(rs, "nav_status"),
                integer(rs, "ship_type"), number(rs, "length_m"), number(rs, "draught_m"), rs.getString("dest_locode"),
                number(rs, "remaining_nm"), number(rs, "sog_mean_6h"), number(rs, "sog_std_6h"),
                number(rs, "sog_drop_ratio"),
                number(rs, "congestion_idx"), rs.getString("congestion_locode"), integer(rs, "vessels_waiting"),
                number(rs, "vessels_usual"), number(rs, "wave_height_m"), number(rs, "wind_speed_ms"),
                number(rs, "chokepoint_idx"), rs.getString("chokepoint_name"), number(rs, "news_idx"),
                number(rs, "disaster_idx"), number(rs, "reported_eta_hours"), number(rs, "gap_minutes"),
                number(rs, "implied_speed_kn"), number(rs, "sog_mean_3h"), number(rs, "radius_nm_3h"),
                number(rs, "draught_change_m"), gap == null ? null : new VesselFeatures.Step(rs.getDouble("step_speed"),
                        rs.getDouble("step_course"), gap, rs.getDouble("step_jump")));
        return new Candidate(features, origin(rs));
    }

    /** With live inputs only, the score keeps the origin of the position: risk_score has no provider for LIVE_OTHER. */
    private static DataOrigin origin(ResultSet rs) throws SQLException {
        DataOrigin position = Rows.origin(rs, "position_origin");
        List<DataOrigin> all = new ArrayList<>(List.of(position));
        if (rs.getArray("origins") != null) {
            for (String origin : (String[]) rs.getArray("origins").getArray()) {
                all.add(DataOrigin.valueOf(origin));
            }
        }
        if (rs.getString("congestion_origin") != null) {
            all.add(Rows.origin(rs, "congestion_origin"));
        }
        DataOrigin least = DataOrigin.leastReal(all);
        return least == DataOrigin.LIVE_OTHER ? position : least;
    }

    private static Double number(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, Double.class);
    }

    private static Integer integer(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, Integer.class);
    }
}
