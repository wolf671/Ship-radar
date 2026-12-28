--liquibase formatted sql

--changeset shipradar:0023-1
--comment: Simulated vessels live on a clock that runs faster. Views compare their ETAs with real timestamps, so the database needs the formula of SimClock too
INSERT INTO app_config (key, value, description) VALUES
    ('sim.clock', jsonb_build_object('real', now(), 'simulated', now(), 'speedup', 10),
     'The simulated clock showed "simulated" at the time "real" and runs "speedup" times faster. Backend changes it when SIM_SPEEDUP changes');
-- With the rights of its owner, because the readers of the views cannot read app_config
CREATE FUNCTION fn_vessel_time(origin text, at timestamptz) RETURNS timestamptz LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog AS
    'SELECT CASE WHEN origin = ''SIMULATED'' THEN (
         SELECT (value ->> ''simulated'')::timestamptz
                + make_interval(secs => (extract(epoch FROM at - (value ->> ''real'')::timestamptz) * (value ->> ''speedup'')::int)::float8)
         FROM public.app_config WHERE key = ''sim.clock'')
     ELSE at END';
COMMENT ON FUNCTION fn_vessel_time(text, timestamptz) IS 'What the clock of a vessel shows at a real time: simulated time for origin SIMULATED, otherwise the same time';
COMMENT ON COLUMN vessel.reported_eta IS 'On the simulated clock for simulated vessels, see fn_vessel_time()';
COMMENT ON COLUMN voyage.reported_eta IS 'On the simulated clock for simulated vessels, see fn_vessel_time(). actual_arrival is always real time';
--rollback COMMENT ON COLUMN voyage.reported_eta IS NULL;
--rollback COMMENT ON COLUMN vessel.reported_eta IS NULL;
--rollback DROP FUNCTION fn_vessel_time(text, timestamptz);
--rollback DELETE FROM app_config WHERE key = 'sim.clock';

--changeset shipradar:0023-2
--comment: ETAs of simulated ships are on the simulated clock, scores and arrivals on the real one. Same columns as before
CREATE OR REPLACE VIEW reporting.v_risk_flat AS
SELECT l.mmsi, coalesce(l.name, 'MMSI ' || l.mmsi) AS vessel_name, l.ship_type, l.lat, l.lon, l.ts,
       y.dest_locode, p.name AS dest_name, coalesce(y.reported_eta, l.reported_eta) AS reported_eta,
       CASE WHEN y.dest_locode IS NOT NULL THEN public.fn_vessel_time(l.data_origin, l.scored_at) + l.eta_hours * interval '1 hour' END AS predicted_eta,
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
COMMENT ON COLUMN reporting.v_risk_flat.reported_eta IS 'For simulated ships on the simulated clock, which runs ahead of the real time';
COMMENT ON COLUMN reporting.v_risk_flat.predicted_eta IS 'For simulated ships on the simulated clock, which runs ahead of the real time';

CREATE OR REPLACE VIEW reporting.v_delay_by_route AS
WITH trip AS MATERIALIZED (
    SELECT y.mmsi, y.status, y.origin_locode, y.dest_locode, x.delay_hours, x.eta_model_origin,
           reporting.least_real(ARRAY[y.data_origin, x.data_origin]) AS data_origin
    FROM public.voyage y
    JOIN LATERAL (
        SELECT extract(epoch FROM public.fn_vessel_time(y.data_origin, y.actual_arrival) - y.reported_eta)::float8 / 3600 AS delay_hours,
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

CREATE OR REPLACE VIEW reporting.v_eta_accuracy AS
WITH arrival AS MATERIALIZED (
    SELECT DISTINCT v.mmsi, c.port_locode, c.ata AS arrived_at, c.data_origin, 1.0 AS pace
    FROM public.port_call c JOIN public.vessel v ON v.mmsi = c.mmsi OR c.mmsi IS NULL AND v.imo = c.imo
    WHERE c.ata > now() - interval '7 days' AND c.ata <= now()
    UNION ALL
    -- No port reports the arrival of a simulated ship
    SELECT mmsi, dest_locode, actual_arrival, data_origin,
           extract(epoch FROM public.fn_vessel_time(data_origin, now()) - public.fn_vessel_time(data_origin, now() - interval '1 hour')) / 3600
    FROM public.voyage
    WHERE status = 'ARRIVED' AND actual_arrival > now() - interval '7 days' AND data_origin <> 'LIVE_DIGITRAFFIC'
)
SELECT a.mmsi, coalesce(v.name, 'MMSI ' || a.mmsi) AS vessel_name, a.port_locode, p.name AS port_name, x.arrived_at, h.hours_before,
       x.predicted_at, x.predicted_arrival, x.reported_arrival,
       round(extract(epoch FROM x.predicted_arrival - x.arrived_at) / 3600, 1) AS model_error_hours,
       round(extract(epoch FROM x.reported_arrival - x.arrived_at) / 3600, 1) AS reported_error_hours,
       s.model_version, reporting.least_real(ARRAY[a.data_origin, s.data_origin]) AS data_origin, s.eta_model_origin
FROM arrival a
JOIN public.vessel v ON v.mmsi = a.mmsi
JOIN public.port p ON p.locode = a.port_locode
CROSS JOIN (VALUES (3), (6), (12), (24)) h (hours_before)
JOIN LATERAL (
    -- No *, or the view would depend on every column that the table ever gets
    SELECT r.scored_at, r.eta_hours, r.delay_hours, r.eta_model_origin, r.model_version, r.data_origin FROM public.risk_score r
    WHERE r.mmsi = a.mmsi AND r.eta_model_origin IS NOT NULL AND r.delay_hours IS NOT NULL
      AND r.scored_at BETWEEN a.arrived_at - (h.hours_before + 1) * interval '1 hour' / a.pace
                          AND a.arrived_at - h.hours_before * interval '1 hour' / a.pace
    ORDER BY r.scored_at DESC LIMIT 1
) s ON true
CROSS JOIN LATERAL (SELECT public.fn_vessel_time(a.data_origin, s.scored_at) AS predicted_at) c
CROSS JOIN LATERAL (
    SELECT public.fn_vessel_time(a.data_origin, a.arrived_at) AS arrived_at, c.predicted_at,
           c.predicted_at + s.eta_hours * interval '1 hour' AS predicted_arrival,
           c.predicted_at + (s.eta_hours - s.delay_hours) * interval '1 hour' AS reported_arrival
) x
-- The prediction was for this port, and for this visit
WHERE a.port_locode = (SELECT y.dest_locode FROM public.voyage y WHERE y.mmsi = a.mmsi AND y.started_at <= s.scored_at
                       ORDER BY y.started_at DESC LIMIT 1)
  AND NOT EXISTS (SELECT FROM arrival e WHERE e.mmsi = a.mmsi AND e.port_locode = a.port_locode
                  AND e.arrived_at > s.scored_at AND e.arrived_at < a.arrived_at);
COMMENT ON COLUMN reporting.v_eta_accuracy.arrived_at IS 'From the port for live ships. Otherwise when the ship reached the port or its anchorage. For simulated ships all times and hours here are on the simulated clock';
--rollback CREATE OR REPLACE VIEW reporting.v_eta_accuracy AS
--rollback WITH arrival AS MATERIALIZED (
--rollback     SELECT DISTINCT v.mmsi, c.port_locode, c.ata AS arrived_at, c.data_origin
--rollback     FROM public.port_call c JOIN public.vessel v ON v.mmsi = c.mmsi OR c.mmsi IS NULL AND v.imo = c.imo
--rollback     WHERE c.ata > now() - interval '7 days' AND c.ata <= now()
--rollback     UNION ALL
--rollback     -- No port reports the arrival of a simulated ship
--rollback     SELECT mmsi, dest_locode, actual_arrival, data_origin FROM public.voyage
--rollback     WHERE status = 'ARRIVED' AND actual_arrival > now() - interval '7 days' AND data_origin <> 'LIVE_DIGITRAFFIC'
--rollback )
--rollback SELECT a.mmsi, coalesce(v.name, 'MMSI ' || a.mmsi) AS vessel_name, a.port_locode, p.name AS port_name, a.arrived_at, h.hours_before,
--rollback        s.scored_at AS predicted_at, x.predicted_arrival, x.reported_arrival,
--rollback        round(extract(epoch FROM x.predicted_arrival - a.arrived_at) / 3600, 1) AS model_error_hours,
--rollback        round(extract(epoch FROM x.reported_arrival - a.arrived_at) / 3600, 1) AS reported_error_hours,
--rollback        s.model_version, reporting.least_real(ARRAY[a.data_origin, s.data_origin]) AS data_origin, s.eta_model_origin
--rollback FROM arrival a
--rollback JOIN public.vessel v ON v.mmsi = a.mmsi
--rollback JOIN public.port p ON p.locode = a.port_locode
--rollback CROSS JOIN (VALUES (3), (6), (12), (24)) h (hours_before)
--rollback JOIN LATERAL (
--rollback     SELECT * FROM public.risk_score r
--rollback     WHERE r.mmsi = a.mmsi AND r.eta_model_origin IS NOT NULL AND r.delay_hours IS NOT NULL
--rollback       AND r.scored_at BETWEEN a.arrived_at - (h.hours_before + 1) * interval '1 hour' AND a.arrived_at - h.hours_before * interval '1 hour'
--rollback     ORDER BY r.scored_at DESC LIMIT 1
--rollback ) s ON true
--rollback CROSS JOIN LATERAL (
--rollback     SELECT s.scored_at + s.eta_hours * interval '1 hour' AS predicted_arrival,
--rollback            s.scored_at + (s.eta_hours - s.delay_hours) * interval '1 hour' AS reported_arrival
--rollback ) x
--rollback -- The prediction was for this port, and for this visit
--rollback WHERE a.port_locode = (SELECT y.dest_locode FROM public.voyage y WHERE y.mmsi = a.mmsi AND y.started_at <= s.scored_at
--rollback                        ORDER BY y.started_at DESC LIMIT 1)
--rollback   AND NOT EXISTS (SELECT FROM arrival e WHERE e.mmsi = a.mmsi AND e.port_locode = a.port_locode
--rollback                   AND e.arrived_at > s.scored_at AND e.arrived_at < a.arrived_at);
--rollback COMMENT ON COLUMN reporting.v_eta_accuracy.arrived_at IS 'From the port for live ships. Otherwise when the ship reached the port or its anchorage';
--rollback CREATE OR REPLACE VIEW reporting.v_delay_by_route AS
--rollback WITH trip AS MATERIALIZED (
--rollback     SELECT y.mmsi, y.status, y.origin_locode, y.dest_locode, x.delay_hours, x.eta_model_origin,
--rollback            reporting.least_real(ARRAY[y.data_origin, x.data_origin]) AS data_origin
--rollback     FROM public.voyage y
--rollback     JOIN LATERAL (
--rollback         SELECT extract(epoch FROM y.actual_arrival - y.reported_eta)::float8 / 3600 AS delay_hours,
--rollback                NULL AS eta_model_origin, y.data_origin
--rollback         WHERE y.status = 'ARRIVED'
--rollback         UNION ALL
--rollback         (SELECT s.delay_hours, s.eta_model_origin, s.data_origin FROM public.risk_score s
--rollback          WHERE y.status = 'UNDERWAY' AND s.mmsi = y.mmsi AND s.scored_at > now() - interval '24 hours'
--rollback          ORDER BY s.scored_at DESC LIMIT 1)
--rollback     ) x ON x.delay_hours IS NOT NULL
--rollback     WHERE y.dest_locode IS NOT NULL
--rollback       AND (y.status = 'UNDERWAY' OR y.status = 'ARRIVED' AND y.actual_arrival > now() - interval '30 days')
--rollback ), part AS (
--rollback     SELECT 'ROUTE' AS kind, coalesce(o.name, 'Unknown port') || ' to ' || d.name AS name, t.*
--rollback     FROM trip t JOIN public.port d ON d.locode = t.dest_locode LEFT JOIN public.port o ON o.locode = t.origin_locode
--rollback     UNION ALL
--rollback     SELECT 'CHOKEPOINT', c.name, t.*
--rollback     FROM trip t
--rollback     JOIN LATERAL (
--rollback         SELECT r.geom FROM public.sea_route r
--rollback         WHERE t.status = 'ARRIVED' AND r.origin = t.origin_locode AND r.dest_locode = t.dest_locode
--rollback         UNION ALL
--rollback         -- As in the score: the rest of the nearest lane to the destination, within 100 nautical miles
--rollback         (SELECT ST_LineSubstring(r.geom::geometry, ST_LineLocatePoint(r.geom::geometry, l.geom::geometry), 1)::geography
--rollback          FROM public.v_vessel_latest l JOIN public.sea_route r ON ST_DWithin(r.geom, l.geom, 185200)
--rollback          WHERE t.status = 'UNDERWAY' AND l.mmsi = t.mmsi AND r.dest_locode = t.dest_locode
--rollback          ORDER BY ST_Distance(r.geom, l.geom) LIMIT 1)
--rollback     ) lane ON true
--rollback     JOIN public.chokepoint c ON ST_DWithin(lane.geom, ST_MakePoint(c.lon, c.lat)::geography, c.radius_km * 1000)
--rollback )
--rollback SELECT kind, name, CASE kind WHEN 'ROUTE' THEN origin_locode END AS origin_locode,
--rollback        CASE kind WHEN 'ROUTE' THEN dest_locode END AS dest_locode, count(*) AS n,
--rollback        count(*) FILTER (WHERE status = 'ARRIVED') AS n_arrived, round(avg(delay_hours)::numeric, 1) AS avg_delay_hours,
--rollback        round(percentile_cont(0.9) WITHIN GROUP (ORDER BY delay_hours)::numeric, 1) AS p90_delay_hours,
--rollback        reporting.least_real(array_agg(DISTINCT data_origin)) AS data_origin, reporting.origin_mix(array_agg(data_origin)) AS origin_mix,
--rollback        reporting.least_real(array_agg(DISTINCT eta_model_origin)) AS eta_model_origin
--rollback FROM part GROUP BY 1, 2, 3, 4;
--rollback CREATE OR REPLACE VIEW reporting.v_risk_flat AS
--rollback SELECT l.mmsi, coalesce(l.name, 'MMSI ' || l.mmsi) AS vessel_name, l.ship_type, l.lat, l.lon, l.ts,
--rollback        y.dest_locode, p.name AS dest_name, coalesce(y.reported_eta, l.reported_eta) AS reported_eta,
--rollback        CASE WHEN y.dest_locode IS NOT NULL THEN l.scored_at + l.eta_hours * interval '1 hour' END AS predicted_eta,
--rollback        round(l.delay_hours::numeric, 1) AS delay_hours,
--rollback        l.risk_score::numeric AS risk_score, l.risk_level, l.top_reason, l.scorer, l.model_version,
--rollback        round((l.components ->> 'congestion')::numeric, 1) AS congestion_points,
--rollback        round((l.components ->> 'weather')::numeric, 1) AS weather_points,
--rollback        round((l.components ->> 'chokepoint')::numeric, 1) AS chokepoint_points,
--rollback        round((l.components ->> 'speed_drop')::numeric, 1) AS speed_drop_points,
--rollback        round((l.components ->> 'news')::numeric, 1) AS news_points,
--rollback        round((l.components ->> 'disaster')::numeric, 1) AS disaster_points,
--rollback        round((l.components ->> 'predicted_delay')::numeric, 1) AS delay_points,
--rollback        l.anomaly_flag, l.scored_at,
--rollback        reporting.least_real(ARRAY[l.data_origin, l.position_origin, l.risk_origin]) AS data_origin, l.eta_model_origin
--rollback FROM public.v_vessel_latest l
--rollback LEFT JOIN LATERAL (
--rollback     SELECT dest_locode, reported_eta FROM public.voyage
--rollback     WHERE mmsi = l.mmsi AND status = 'UNDERWAY' ORDER BY started_at DESC NULLS LAST LIMIT 1
--rollback ) y ON true
--rollback LEFT JOIN public.port p ON p.locode = y.dest_locode
--rollback WHERE l.ts IS NOT NULL AND l.risk_score IS NOT NULL;
--rollback COMMENT ON COLUMN reporting.v_risk_flat.predicted_eta IS NULL;
--rollback COMMENT ON COLUMN reporting.v_risk_flat.reported_eta IS NULL;

--changeset shipradar:0023-3
--comment: The vessel panel shows the distance that the score was made with
ALTER TABLE risk_score ADD COLUMN remaining_nm double precision CHECK (remaining_nm >= 0);
COMMENT ON COLUMN risk_score.remaining_nm IS 'Nautical miles left to the destination along the sea route. Null when unknown';
--rollback ALTER TABLE risk_score DROP COLUMN remaining_nm;

--changeset shipradar:0023-4
--comment: Arrival times of simulated ships from before the simulated clock are in real time and were made with a tenth of the distance. They cannot be converted
UPDATE vessel SET reported_eta = NULL WHERE data_origin = 'SIMULATED' AND reported_eta IS NOT NULL;
UPDATE voyage SET reported_eta = NULL WHERE data_origin = 'SIMULATED' AND reported_eta IS NOT NULL;
UPDATE risk_score SET eta_hours = NULL, delay_hours = NULL
WHERE mmsi IN (SELECT mmsi FROM vessel WHERE data_origin = 'SIMULATED') AND (eta_hours IS NOT NULL OR delay_hours IS NOT NULL);
--rollback empty

--changeset shipradar:0023-5 context:demo
--comment: One simulated ship sails to Suez, so its distance needs the port. The lanes from Suez exist, and a lane has the same length both ways
INSERT INTO port (locode, name, country, lat, lon, portwatch_id, is_demo_focus, source) VALUES
    ('EGSUZ', 'Suez', 'EG', 29.95101, 32.53064, 'port71', true, 'IMF PortWatch')
ON CONFLICT DO NOTHING;
INSERT INTO anchorage (port_locode, name, geom, source) VALUES
    ('EGSUZ', 'Approximate anchorage', ST_MakeEnvelope(32.50, 29.82, 32.60, 29.90, 4326)::geography, 'Approximate rectangle for the demo')
ON CONFLICT DO NOTHING;
UPDATE sea_route SET origin = 'EGSUZ' WHERE origin = 'Suez';
INSERT INTO sea_route (origin, dest_locode, geom, source)
SELECT dest_locode, 'EGSUZ', ST_Reverse(geom::geometry)::geography, source || ', reversed' FROM sea_route WHERE origin = 'EGSUZ'
ON CONFLICT DO NOTHING;
--rollback DELETE FROM sea_route WHERE dest_locode = 'EGSUZ';
--rollback UPDATE sea_route SET origin = 'Suez' WHERE origin = 'EGSUZ';
--rollback DELETE FROM anchorage WHERE port_locode = 'EGSUZ';
--rollback DELETE FROM port WHERE locode = 'EGSUZ';
