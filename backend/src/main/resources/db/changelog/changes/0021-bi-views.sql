--liquibase formatted sql

--changeset shipradar:0021-1
--comment: Scores are deleted after 7 days. This keeps a daily summary per port, which backend adds to every 10 minutes
CREATE TABLE risk_daily (
    day         date NOT NULL,
    port_locode text NOT NULL REFERENCES port,
    score_sum   numeric NOT NULL,
    score_count bigint NOT NULL CHECK (score_count > 0),
    high_count  integer NOT NULL,
    data_origin text NOT NULL CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL')),
    PRIMARY KEY (day, port_locode)
);
COMMENT ON TABLE risk_daily IS 'Risk per day and destination port. score_sum / score_count is the average, because samples are added during the day';
COMMENT ON COLUMN risk_daily.high_count IS 'Most ships with HIGH at the same time that day';
--rollback DROP TABLE risk_daily;

--changeset shipradar:0021-2
--comment: Views for dashboards and BI tools, with the column names of the reports. They replace those of 0020
DROP VIEW reporting.v_delay_by_route;
DROP VIEW reporting.v_port_risk_summary;
DROP VIEW reporting.v_congestion_trend;
DROP VIEW reporting.v_risk_flat;

CREATE FUNCTION reporting.origin_mix(origins text[]) RETURNS text LANGUAGE sql IMMUTABLE AS
    'SELECT string_agg(o || '' '' || n, '', '' ORDER BY n DESC, o)
     FROM (SELECT o, count(*) AS n FROM unnest(origins) o WHERE o IS NOT NULL GROUP BY o) x';
COMMENT ON FUNCTION reporting.origin_mix(text[]) IS 'How many records come from each origin, like LIVE_DIGITRAFFIC 20, SIMULATED 1';

CREATE VIEW reporting.v_risk_flat AS
SELECT l.mmsi, coalesce(l.name, 'MMSI ' || l.mmsi) AS vessel_name, l.ship_type, l.lat, l.lon, l.ts,
       y.dest_locode, p.name AS dest_name, coalesce(y.reported_eta, l.reported_eta) AS reported_eta,
       CASE WHEN y.dest_locode IS NOT NULL THEN l.scored_at + l.eta_hours * interval '1 hour' END AS predicted_eta,
       round(l.delay_hours::numeric, 1) AS delay_hours,
       l.risk_score::numeric AS risk_score, l.risk_level, l.top_reason, l.scorer, l.model_version,
       round((l.components ->> 'congestion')::numeric, 1) AS congestion_points,
       round((l.components ->> 'weather')::numeric, 1) AS weather_points,
       round((l.components ->> 'chokepoint')::numeric, 1) AS chokepoint_points,
       round((l.components ->> 'speed_drop')::numeric, 1) AS speed_drop_points,
       round((l.components ->> 'news')::numeric, 1) AS news_points,
       round((l.components ->> 'disaster')::numeric, 1) AS disaster_points,
       round((l.components ->> 'predicted_delay')::numeric, 1) AS delay_points,
       l.anomaly_flag, l.scored_at,
       reporting.least_real(ARRAY[l.data_origin, l.position_origin, l.risk_origin]) AS data_origin, l.eta_model_origin
FROM public.v_vessel_latest l
LEFT JOIN LATERAL (
    SELECT dest_locode, reported_eta FROM public.voyage
    WHERE mmsi = l.mmsi AND status = 'UNDERWAY' ORDER BY started_at DESC NULLS LAST LIMIT 1
) y ON true
LEFT JOIN public.port p ON p.locode = y.dest_locode
WHERE l.ts IS NOT NULL AND l.risk_score IS NOT NULL;
COMMENT ON VIEW reporting.v_risk_flat IS 'One row per ship with its latest risk score, from 0 to 100. The points of each factor add up to it';
COMMENT ON COLUMN reporting.v_risk_flat.ts IS 'Time of the latest position';
COMMENT ON COLUMN reporting.v_risk_flat.dest_locode IS 'Null when the destination is not a known port';
COMMENT ON COLUMN reporting.v_risk_flat.risk_level IS 'LOW, MEDIUM (from 40) or HIGH (from 70)';
COMMENT ON COLUMN reporting.v_risk_flat.data_origin IS 'LIVE_DIGITRAFFIC, LIVE_OTHER, REPLAY, SIMULATED, SYNTHETIC or PAID_TRIAL';
COMMENT ON COLUMN reporting.v_risk_flat.delay_hours IS 'Predicted arrival minus reported arrival. Negative means early';
COMMENT ON COLUMN reporting.v_risk_flat.eta_model_origin IS 'Origin of the training data behind predicted_eta and delay_hours. Null without the model';

CREATE VIEW reporting.v_congestion_trend AS
SELECT d.port_locode, p.name AS port_name, d.day, d.vessels_waiting, round(d.median_wait_hours::numeric, 1) AS median_wait_hours,
       d.portwatch_calls, d.source, d.data_origin
FROM public.port_congestion_daily d JOIN public.port p ON p.locode = d.port_locode
WHERE d.day > current_date - 90;
COMMENT ON VIEW reporting.v_congestion_trend IS 'Per port, day and source, for 90 days. Source ais has vessels_waiting, source portwatch has portwatch_calls';
COMMENT ON COLUMN reporting.v_congestion_trend.median_wait_hours IS 'Always null: nothing computes it yet';
COMMENT ON COLUMN reporting.v_congestion_trend.portwatch_calls IS 'Ships that called at the port that day';

CREATE VIEW reporting.v_port_risk_summary AS
SELECT p.locode AS port_locode, p.name AS port_name, p.country, coalesce(r.ships, 0) AS ships_total,
       coalesce(r.high, 0) AS ships_high, coalesce(r.medium, 0) AS ships_medium, r.avg_risk_score, r.max_risk_score,
       r.avg_delay_hours, w.vessels_waiting AS waiting_now,
       reporting.least_real(ARRAY[r.data_origin, w.data_origin]) AS data_origin, r.origin_mix, r.eta_model_origin
FROM public.port p
LEFT JOIN (
    SELECT dest_locode, count(*) AS ships, count(*) FILTER (WHERE risk_level = 'HIGH') AS high,
           count(*) FILTER (WHERE risk_level = 'MEDIUM') AS medium, round(avg(risk_score), 1) AS avg_risk_score,
           max(risk_score) AS max_risk_score, round(avg(delay_hours), 1) AS avg_delay_hours,
           reporting.least_real(array_agg(DISTINCT data_origin)) AS data_origin,
           reporting.origin_mix(array_agg(data_origin)) AS origin_mix,
           reporting.least_real(array_agg(DISTINCT eta_model_origin)) AS eta_model_origin
    FROM reporting.v_risk_flat GROUP BY dest_locode
) r ON r.dest_locode = p.locode
LEFT JOIN LATERAL (
    SELECT vessels_waiting, data_origin FROM reporting.v_congestion_trend
    WHERE port_locode = p.locode AND vessels_waiting IS NOT NULL AND day >= current_date - 1 ORDER BY day DESC LIMIT 1
) w ON true;
COMMENT ON VIEW reporting.v_port_risk_summary IS 'One row per port: ships on their way to it with their risk, and the ships waiting there';
COMMENT ON COLUMN reporting.v_port_risk_summary.waiting_now IS 'Latest count of today or yesterday. Null without one';
COMMENT ON COLUMN reporting.v_port_risk_summary.avg_delay_hours IS 'Predicted. Negative means early';
COMMENT ON COLUMN reporting.v_port_risk_summary.origin_mix IS 'Ships per origin. data_origin is the least real one, and covers the waiting ships too';
COMMENT ON COLUMN reporting.v_port_risk_summary.eta_model_origin IS 'Origin of the training data behind the predicted delays. Null without the model';

CREATE VIEW reporting.v_delay_by_route AS
WITH trip AS MATERIALIZED (
    SELECT y.mmsi, y.status, y.origin_locode, y.dest_locode, x.delay_hours, x.eta_model_origin,
           reporting.least_real(ARRAY[y.data_origin, x.data_origin]) AS data_origin
    FROM public.voyage y
    JOIN LATERAL (
        SELECT extract(epoch FROM y.actual_arrival - y.reported_eta)::float8 / 3600 AS delay_hours,
               NULL AS eta_model_origin, y.data_origin
        WHERE y.status = 'ARRIVED'
        UNION ALL
        (SELECT s.delay_hours, s.eta_model_origin, s.data_origin FROM public.risk_score s
         WHERE y.status = 'UNDERWAY' AND s.mmsi = y.mmsi AND s.scored_at > now() - interval '24 hours'
         ORDER BY s.scored_at DESC LIMIT 1)
    ) x ON x.delay_hours IS NOT NULL
    WHERE y.dest_locode IS NOT NULL
      AND (y.status = 'UNDERWAY' OR y.status = 'ARRIVED' AND y.actual_arrival > now() - interval '30 days')
), part AS (
    SELECT 'ROUTE' AS kind, coalesce(o.name, 'Unknown port') || ' to ' || d.name AS name, t.*
    FROM trip t JOIN public.port d ON d.locode = t.dest_locode LEFT JOIN public.port o ON o.locode = t.origin_locode
    UNION ALL
    SELECT 'CHOKEPOINT', c.name, t.*
    FROM trip t
    JOIN LATERAL (
        SELECT r.geom FROM public.sea_route r
        WHERE t.status = 'ARRIVED' AND r.origin = t.origin_locode AND r.dest_locode = t.dest_locode
        UNION ALL
        -- As in the score: the rest of the nearest lane to the destination, within 100 nautical miles
        (SELECT ST_LineSubstring(r.geom::geometry, ST_LineLocatePoint(r.geom::geometry, l.geom::geometry), 1)::geography
         FROM public.v_vessel_latest l JOIN public.sea_route r ON ST_DWithin(r.geom, l.geom, 185200)
         WHERE t.status = 'UNDERWAY' AND l.mmsi = t.mmsi AND r.dest_locode = t.dest_locode
         ORDER BY ST_Distance(r.geom, l.geom) LIMIT 1)
    ) lane ON true
    JOIN public.chokepoint c ON ST_DWithin(lane.geom, ST_MakePoint(c.lon, c.lat)::geography, c.radius_km * 1000)
)
SELECT kind, name, CASE kind WHEN 'ROUTE' THEN origin_locode END AS origin_locode,
       CASE kind WHEN 'ROUTE' THEN dest_locode END AS dest_locode, count(*) AS n,
       count(*) FILTER (WHERE status = 'ARRIVED') AS n_arrived, round(avg(delay_hours)::numeric, 1) AS avg_delay_hours,
       round(percentile_cont(0.9) WITHIN GROUP (ORDER BY delay_hours)::numeric, 1) AS p90_delay_hours,
       reporting.least_real(array_agg(DISTINCT data_origin)) AS data_origin, reporting.origin_mix(array_agg(data_origin)) AS origin_mix,
       reporting.least_real(array_agg(DISTINCT eta_model_origin)) AS eta_model_origin
FROM part GROUP BY 1, 2, 3, 4;
COMMENT ON VIEW reporting.v_delay_by_route IS 'Hours of delay against the reported arrival, per route and per chokepoint. Actual for voyages that arrived in the last 30 days, predicted for ships at sea';
COMMENT ON COLUMN reporting.v_delay_by_route.kind IS 'ROUTE or CHOKEPOINT. A voyage counts in both, so filter on one of them';
COMMENT ON COLUMN reporting.v_delay_by_route.name IS 'Like Mundra to Jebel Ali, or the name of the chokepoint. A chokepoint counts ships that still have it ahead, and arrived ones with a known origin';
COMMENT ON COLUMN reporting.v_delay_by_route.n IS 'Voyages with a delay, late or early';
COMMENT ON COLUMN reporting.v_delay_by_route.p90_delay_hours IS '90% of the voyages have a smaller delay. Says little when n is below 10';
COMMENT ON COLUMN reporting.v_delay_by_route.eta_model_origin IS 'Origin of the training data behind the predicted delays. Null without any';

CREATE VIEW reporting.v_score_history_daily AS
SELECT d.day, d.port_locode, p.name AS port_name, round(d.score_sum / d.score_count, 1) AS avg_risk, d.high_count, d.data_origin
FROM public.risk_daily d JOIN public.port p ON p.locode = d.port_locode;
COMMENT ON VIEW reporting.v_score_history_daily IS 'Risk of the ships on their way to each port, per day (UTC)';
COMMENT ON COLUMN reporting.v_score_history_daily.high_count IS 'Most ships with HIGH at the same time that day';
--rollback DROP VIEW reporting.v_score_history_daily;
--rollback DROP VIEW reporting.v_delay_by_route;
--rollback DROP VIEW reporting.v_port_risk_summary;
--rollback DROP VIEW reporting.v_congestion_trend;
--rollback DROP VIEW reporting.v_risk_flat;
--rollback DROP FUNCTION reporting.origin_mix(text[]);
--rollback CREATE VIEW reporting.v_risk_flat AS
--rollback SELECT l.mmsi, coalesce(l.name, 'MMSI ' || l.mmsi) AS vessel_name, l.risk_score::numeric AS risk_score, l.risk_level, l.top_reason,
--rollback        round((l.components ->> 'congestion')::numeric, 1) AS congestion_points,
--rollback        round((l.components ->> 'weather')::numeric, 1) AS weather_points,
--rollback        round((l.components ->> 'chokepoint')::numeric, 1) AS chokepoint_points,
--rollback        round((l.components ->> 'speed_drop')::numeric, 1) AS speed_drop_points,
--rollback        round((l.components ->> 'news')::numeric, 1) AS news_points,
--rollback        round((l.components ->> 'disaster')::numeric, 1) AS disaster_points,
--rollback        round((l.components ->> 'predicted_delay')::numeric, 1) AS delay_points,
--rollback        y.dest_locode AS destination_locode, p.name AS destination_port,
--rollback        round(l.eta_hours::numeric, 1) AS eta_hours, round(l.delay_hours::numeric, 1) AS delay_hours,
--rollback        l.anomaly_flag, l.ts AS last_seen_at, l.scored_at,
--rollback        reporting.least_real(ARRAY[l.data_origin, l.position_origin, l.risk_origin]) AS data_origin, l.eta_model_origin
--rollback FROM public.v_vessel_latest l
--rollback LEFT JOIN LATERAL (
--rollback     SELECT dest_locode FROM public.voyage
--rollback     WHERE mmsi = l.mmsi AND status = 'UNDERWAY' ORDER BY started_at DESC NULLS LAST LIMIT 1
--rollback ) y ON true
--rollback LEFT JOIN public.port p ON p.locode = y.dest_locode
--rollback WHERE l.ts IS NOT NULL AND l.risk_score IS NOT NULL;
--rollback COMMENT ON VIEW reporting.v_risk_flat IS 'One row per ship with its latest risk score, from 0 to 100. The points of each factor add up to it';
--rollback COMMENT ON COLUMN reporting.v_risk_flat.risk_level IS 'LOW, MEDIUM (from 40) or HIGH (from 70)';
--rollback COMMENT ON COLUMN reporting.v_risk_flat.data_origin IS 'LIVE_DIGITRAFFIC, LIVE_OTHER, REPLAY, SIMULATED, SYNTHETIC or PAID_TRIAL';
--rollback COMMENT ON COLUMN reporting.v_risk_flat.delay_hours IS 'Predicted arrival minus reported arrival. Negative means early';
--rollback COMMENT ON COLUMN reporting.v_risk_flat.eta_model_origin IS 'Origin of the training data behind eta_hours and delay_hours. Null without the model';
--rollback CREATE VIEW reporting.v_congestion_trend AS
--rollback SELECT d.port_locode, p.name AS port_name, d.day, d.vessels_waiting AS ships_waiting,
--rollback        round(d.median_wait_hours::numeric, 1) AS median_wait_hours, d.portwatch_calls AS port_calls, d.source, d.data_origin
--rollback FROM public.port_congestion_daily d JOIN public.port p ON p.locode = d.port_locode
--rollback WHERE d.day > current_date - 90;
--rollback COMMENT ON VIEW reporting.v_congestion_trend IS 'Per port, day and source, for 90 days. Source ais has ships_waiting, source portwatch has port_calls';
--rollback CREATE VIEW reporting.v_port_risk_summary AS
--rollback SELECT p.locode AS port_locode, p.name AS port_name, p.country, coalesce(r.ships, 0) AS inbound_ships, r.avg_risk_score,
--rollback        r.max_risk_score, coalesce(r.high, 0) AS high_risk_ships, coalesce(r.medium, 0) AS medium_risk_ships,
--rollback        w.ships_waiting, w.day AS waiting_day, reporting.least_real(ARRAY[r.data_origin, w.data_origin]) AS data_origin
--rollback FROM public.port p
--rollback LEFT JOIN (
--rollback     SELECT destination_locode, count(*) AS ships, round(avg(risk_score), 1) AS avg_risk_score, max(risk_score) AS max_risk_score,
--rollback            count(*) FILTER (WHERE risk_level = 'HIGH') AS high, count(*) FILTER (WHERE risk_level = 'MEDIUM') AS medium,
--rollback            reporting.least_real(array_agg(DISTINCT data_origin)) AS data_origin
--rollback     FROM reporting.v_risk_flat GROUP BY destination_locode
--rollback ) r ON r.destination_locode = p.locode
--rollback LEFT JOIN LATERAL (
--rollback     SELECT ships_waiting, day, data_origin FROM reporting.v_congestion_trend
--rollback     WHERE port_locode = p.locode AND ships_waiting IS NOT NULL ORDER BY day DESC LIMIT 1
--rollback ) w ON true;
--rollback COMMENT ON VIEW reporting.v_port_risk_summary IS 'One row per port: ships on their way to it with their risk, and the latest count of ships waiting';
--rollback CREATE VIEW reporting.v_delay_by_route AS
--rollback SELECT coalesce(o.name, 'Unknown port') || ' to ' || d.name AS route, y.origin_locode, y.dest_locode AS destination_locode,
--rollback        count(*) AS voyages, count(*) FILTER (WHERE y.status = 'ARRIVED') AS arrived_voyages,
--rollback        round(avg(x.delay_hours)::numeric, 1) AS avg_delay_hours, round(max(x.delay_hours)::numeric, 1) AS max_delay_hours,
--rollback        reporting.least_real(array_agg(DISTINCT y.data_origin)) AS data_origin,
--rollback        reporting.least_real(array_agg(DISTINCT x.eta_model_origin)) AS eta_model_origin
--rollback FROM public.voyage y
--rollback JOIN public.port d ON d.locode = y.dest_locode
--rollback LEFT JOIN public.port o ON o.locode = y.origin_locode
--rollback LEFT JOIN LATERAL (
--rollback     SELECT extract(epoch FROM y.actual_arrival - y.reported_eta) / 3600 AS delay_hours, NULL AS eta_model_origin
--rollback     WHERE y.status = 'ARRIVED'
--rollback     UNION ALL
--rollback     (SELECT s.delay_hours, s.eta_model_origin FROM public.risk_score s
--rollback      WHERE y.status = 'UNDERWAY' AND s.mmsi = y.mmsi AND s.scored_at > now() - interval '24 hours'
--rollback      ORDER BY s.scored_at DESC LIMIT 1)
--rollback ) x ON true
--rollback WHERE y.status = 'UNDERWAY' OR y.status = 'ARRIVED' AND y.actual_arrival > now() - interval '30 days'
--rollback GROUP BY 1, 2, 3;
--rollback COMMENT ON VIEW reporting.v_delay_by_route IS 'Per route: hours of delay against the reported arrival. Actual for voyages that arrived in the last 30 days, predicted for ships at sea';
--rollback COMMENT ON COLUMN reporting.v_delay_by_route.eta_model_origin IS 'Origin of the training data behind the predicted delays. Null without any';
--rollback GRANT SELECT ON reporting.v_risk_flat, reporting.v_congestion_trend, reporting.v_port_risk_summary, reporting.v_delay_by_route TO app_readonly;

--changeset shipradar:0021-3 splitStatements:false
--comment: A role for Power BI and Metabase. Like ml_reader, it can log in only while its password is set in .env
DO $$
BEGIN
    -- Roles belong to the whole server, so another database may have created it already
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'bi_reader') THEN
        CREATE ROLE bi_reader NOLOGIN;
    END IF;
END
$$;
ALTER ROLE bi_reader CONNECTION LIMIT 20;
ALTER ROLE bi_reader SET default_transaction_read_only = on;
ALTER ROLE bi_reader SET statement_timeout = '60s';
ALTER ROLE bi_reader SET temp_file_limit = '1GB';
ALTER ROLE bi_reader SET search_path = reporting;
--rollback DROP ROLE IF EXISTS bi_reader;

--changeset shipradar:0021-4
--comment: Who may read the views. The four new ones lost the grants of 0020
GRANT USAGE ON SCHEMA reporting TO ml_reader, bi_reader;
GRANT SELECT ON reporting.v_vessel_latest, reporting.v_risk_flat, reporting.v_congestion_trend, reporting.v_port_risk_summary,
    reporting.v_delay_by_route, reporting.v_score_history_daily TO ml_reader, app_readonly, bi_reader;
COMMENT ON SCHEMA reporting IS 'Views for generated SQL, reports, BI tools and training. See docs/BI.md and docs/SECURITY.md';
--rollback COMMENT ON SCHEMA reporting IS 'What generated SQL may read, through the role app_readonly. See docs/SECURITY.md';
--rollback REVOKE SELECT ON reporting.v_risk_flat, reporting.v_congestion_trend, reporting.v_port_risk_summary, reporting.v_delay_by_route, reporting.v_score_history_daily FROM app_readonly;
--rollback REVOKE ALL ON ALL TABLES IN SCHEMA reporting FROM ml_reader, bi_reader;
--rollback REVOKE USAGE ON SCHEMA reporting FROM ml_reader, bi_reader;
