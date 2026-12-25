--liquibase formatted sql

--changeset shipradar:0020-1
--comment: The least-real origin among several, as DataOrigin.leastReal in backend. Totals need it
CREATE SCHEMA reporting;
COMMENT ON SCHEMA reporting IS 'What generated SQL may read, through the role app_readonly. See docs/SECURITY.md';
CREATE FUNCTION reporting.least_real(origins text[]) RETURNS text LANGUAGE sql IMMUTABLE AS
    'SELECT o FROM unnest(origins) o WHERE o IS NOT NULL
     ORDER BY array_position(ARRAY[''SYNTHETIC'', ''SIMULATED'', ''REPLAY'', ''PAID_TRIAL'', ''LIVE_OTHER'', ''LIVE_DIGITRAFFIC''], o) LIMIT 1';
--rollback DROP FUNCTION reporting.least_real(text[]);
--rollback DROP SCHEMA reporting;

--changeset shipradar:0020-2
--comment: Five views for questions in plain language. Names and units are spelled out, because an LLM reads them
CREATE VIEW reporting.v_vessel_latest AS
SELECT mmsi, coalesce(name, 'MMSI ' || mmsi) AS vessel_name, ship_type, length_m, destination_raw AS reported_destination,
       reported_eta, lat, lon, sog AS speed_knots, cog AS course_degrees, ts AS last_seen_at,
       risk_score::numeric AS risk_score, risk_level,
       reporting.least_real(ARRAY[data_origin, position_origin, risk_origin]) AS data_origin
FROM public.v_vessel_latest WHERE ts IS NOT NULL;
COMMENT ON VIEW reporting.v_vessel_latest IS 'Ships seen in the last 24 hours with their latest position. Risk is null before the first score';

CREATE VIEW reporting.v_risk_flat AS
SELECT l.mmsi, coalesce(l.name, 'MMSI ' || l.mmsi) AS vessel_name, l.risk_score::numeric AS risk_score, l.risk_level, l.top_reason,
       round((l.components ->> 'congestion')::numeric, 1) AS congestion_points,
       round((l.components ->> 'weather')::numeric, 1) AS weather_points,
       round((l.components ->> 'chokepoint')::numeric, 1) AS chokepoint_points,
       round((l.components ->> 'speed_drop')::numeric, 1) AS speed_drop_points,
       round((l.components ->> 'news')::numeric, 1) AS news_points,
       round((l.components ->> 'disaster')::numeric, 1) AS disaster_points,
       round((l.components ->> 'predicted_delay')::numeric, 1) AS delay_points,
       y.dest_locode AS destination_locode, p.name AS destination_port,
       round(l.eta_hours::numeric, 1) AS eta_hours, round(l.delay_hours::numeric, 1) AS delay_hours,
       l.anomaly_flag, l.ts AS last_seen_at, l.scored_at,
       reporting.least_real(ARRAY[l.data_origin, l.position_origin, l.risk_origin]) AS data_origin, l.eta_model_origin
FROM public.v_vessel_latest l
LEFT JOIN LATERAL (
    SELECT dest_locode FROM public.voyage
    WHERE mmsi = l.mmsi AND status = 'UNDERWAY' ORDER BY started_at DESC NULLS LAST LIMIT 1
) y ON true
LEFT JOIN public.port p ON p.locode = y.dest_locode
WHERE l.ts IS NOT NULL AND l.risk_score IS NOT NULL;
COMMENT ON VIEW reporting.v_risk_flat IS 'One row per ship with its latest risk score, from 0 to 100. The points of each factor add up to it';
COMMENT ON COLUMN reporting.v_risk_flat.risk_level IS 'LOW, MEDIUM (from 40) or HIGH (from 70)';
COMMENT ON COLUMN reporting.v_risk_flat.data_origin IS 'LIVE_DIGITRAFFIC, LIVE_OTHER, REPLAY, SIMULATED, SYNTHETIC or PAID_TRIAL';
COMMENT ON COLUMN reporting.v_risk_flat.delay_hours IS 'Predicted arrival minus reported arrival. Negative means early';
COMMENT ON COLUMN reporting.v_risk_flat.eta_model_origin IS 'Origin of the training data behind eta_hours and delay_hours. Null without the model';

CREATE VIEW reporting.v_congestion_trend AS
SELECT d.port_locode, p.name AS port_name, d.day, d.vessels_waiting AS ships_waiting,
       round(d.median_wait_hours::numeric, 1) AS median_wait_hours, d.portwatch_calls AS port_calls, d.source, d.data_origin
FROM public.port_congestion_daily d JOIN public.port p ON p.locode = d.port_locode
WHERE d.day > current_date - 90;
COMMENT ON VIEW reporting.v_congestion_trend IS 'Per port, day and source, for 90 days. Source ais has ships_waiting, source portwatch has port_calls';

CREATE VIEW reporting.v_port_risk_summary AS
SELECT p.locode AS port_locode, p.name AS port_name, p.country, coalesce(r.ships, 0) AS inbound_ships, r.avg_risk_score,
       r.max_risk_score, coalesce(r.high, 0) AS high_risk_ships, coalesce(r.medium, 0) AS medium_risk_ships,
       w.ships_waiting, w.day AS waiting_day, reporting.least_real(ARRAY[r.data_origin, w.data_origin]) AS data_origin
FROM public.port p
LEFT JOIN (
    SELECT destination_locode, count(*) AS ships, round(avg(risk_score), 1) AS avg_risk_score, max(risk_score) AS max_risk_score,
           count(*) FILTER (WHERE risk_level = 'HIGH') AS high, count(*) FILTER (WHERE risk_level = 'MEDIUM') AS medium,
           reporting.least_real(array_agg(DISTINCT data_origin)) AS data_origin
    FROM reporting.v_risk_flat GROUP BY destination_locode
) r ON r.destination_locode = p.locode
LEFT JOIN LATERAL (
    SELECT ships_waiting, day, data_origin FROM reporting.v_congestion_trend
    WHERE port_locode = p.locode AND ships_waiting IS NOT NULL ORDER BY day DESC LIMIT 1
) w ON true;
COMMENT ON VIEW reporting.v_port_risk_summary IS 'One row per port: ships on their way to it with their risk, and the latest count of ships waiting';

CREATE VIEW reporting.v_delay_by_route AS
SELECT coalesce(o.name, 'Unknown') || ' to ' || d.name AS route, y.origin_locode, y.dest_locode AS destination_locode,
       count(*) AS voyages, count(*) FILTER (WHERE y.status = 'ARRIVED') AS arrived_voyages,
       round(avg(x.delay_hours)::numeric, 1) AS avg_delay_hours, round(max(x.delay_hours)::numeric, 1) AS max_delay_hours,
       reporting.least_real(array_agg(DISTINCT y.data_origin)) AS data_origin,
       reporting.least_real(array_agg(DISTINCT x.eta_model_origin)) AS eta_model_origin
FROM public.voyage y
JOIN public.port d ON d.locode = y.dest_locode
LEFT JOIN public.port o ON o.locode = y.origin_locode
LEFT JOIN LATERAL (
    SELECT extract(epoch FROM y.actual_arrival - y.reported_eta) / 3600 AS delay_hours, NULL AS eta_model_origin
    WHERE y.status = 'ARRIVED'
    UNION ALL
    (SELECT s.delay_hours, s.eta_model_origin FROM public.risk_score s
     WHERE y.status = 'UNDERWAY' AND s.mmsi = y.mmsi AND s.scored_at > now() - interval '24 hours'
     ORDER BY s.scored_at DESC LIMIT 1)
) x ON true
WHERE y.status = 'UNDERWAY' OR y.status = 'ARRIVED' AND y.actual_arrival > now() - interval '30 days'
GROUP BY 1, 2, 3;
COMMENT ON VIEW reporting.v_delay_by_route IS 'Per route: hours of delay against the reported arrival. Actual for voyages that arrived in the last 30 days, predicted for ships at sea';
COMMENT ON COLUMN reporting.v_delay_by_route.eta_model_origin IS 'Origin of the training data behind the predicted delays. Null without any';
--rollback DROP VIEW reporting.v_delay_by_route;
--rollback DROP VIEW reporting.v_port_risk_summary;
--rollback DROP VIEW reporting.v_congestion_trend;
--rollback DROP VIEW reporting.v_risk_flat;
--rollback DROP VIEW reporting.v_vessel_latest;

--changeset shipradar:0020-3
--comment: The role of generated SQL: these views, no table. Backend gives it a new password when it first needs the login
GRANT USAGE ON SCHEMA reporting TO app_readonly;
GRANT SELECT ON reporting.v_vessel_latest, reporting.v_risk_flat, reporting.v_congestion_trend, reporting.v_port_risk_summary,
    reporting.v_delay_by_route TO app_readonly;
ALTER ROLE app_readonly SET search_path = reporting;
-- A large join must not fill the disk
ALTER ROLE app_readonly SET temp_file_limit = '100MB';
-- Every role could call it, and it deletes positions
REVOKE EXECUTE ON FUNCTION fn_purge_old_positions(integer) FROM PUBLIC;
--rollback GRANT EXECUTE ON FUNCTION fn_purge_old_positions(integer) TO PUBLIC;
--rollback ALTER ROLE app_readonly RESET temp_file_limit;
--rollback ALTER ROLE app_readonly RESET search_path;
--rollback REVOKE ALL ON ALL TABLES IN SCHEMA reporting FROM app_readonly;
--rollback REVOKE ALL ON SCHEMA reporting FROM app_readonly;

--changeset shipradar:0020-4
--comment: Backend logs every question here with its SQL, under table_name ask. That is not a change to a table
COMMENT ON TABLE audit_log IS 'Change history, written by fn_audit. Rows with table_name ask are questions with their generated SQL, written by backend';
--rollback COMMENT ON TABLE audit_log IS 'Change history, written only by fn_audit';
