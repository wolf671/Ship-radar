--liquibase formatted sql

--changeset shipradar:0024-1
--comment: Ships from Open Waters AIS are LIVE_OTHER, and such a record must also say which receiver network heard the ship
ALTER TABLE vessel DROP CONSTRAINT vessel_data_origin_check, ADD COLUMN position_source text,
    ADD CONSTRAINT vessel_data_origin_check CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'LIVE_OTHER', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL')),
    ADD CONSTRAINT vessel_position_source_check CHECK (data_origin <> 'LIVE_OTHER' OR position_source IS NOT NULL);
ALTER TABLE vessel_position DROP CONSTRAINT vessel_position_data_origin_check, ADD COLUMN position_source text,
    ADD CONSTRAINT vessel_position_data_origin_check CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'LIVE_OTHER', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL')),
    ADD CONSTRAINT vessel_position_position_source_check CHECK (data_origin <> 'LIVE_OTHER' OR position_source IS NOT NULL);
ALTER TABLE voyage DROP CONSTRAINT voyage_data_origin_check, ADD COLUMN position_source text,
    ADD CONSTRAINT voyage_data_origin_check CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'LIVE_OTHER', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL')),
    ADD CONSTRAINT voyage_position_source_check CHECK (data_origin <> 'LIVE_OTHER' OR position_source IS NOT NULL);
ALTER TABLE risk_score DROP CONSTRAINT risk_score_data_origin_check, ADD COLUMN position_source text,
    ADD CONSTRAINT risk_score_data_origin_check CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'LIVE_OTHER', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL')),
    ADD CONSTRAINT risk_score_position_source_check CHECK (data_origin <> 'LIVE_OTHER' OR position_source IS NOT NULL);
COMMENT ON COLUMN vessel.position_source IS 'Who heard the latest position when it came through Open Waters AIS, like aishub or station. Otherwise null';
COMMENT ON COLUMN vessel_position.position_source IS 'Who heard the ship when the position came through Open Waters AIS. Otherwise null';
COMMENT ON COLUMN voyage.position_source IS 'position_source of the vessel when a LIVE_OTHER voyage began. Otherwise null';
COMMENT ON COLUMN risk_score.position_source IS 'position_source of the vessel at the time of a LIVE_OTHER score. Otherwise null';
--rollback DELETE FROM risk_score WHERE data_origin = 'LIVE_OTHER' OR mmsi IN (SELECT mmsi FROM vessel WHERE data_origin = 'LIVE_OTHER');
--rollback DELETE FROM voyage WHERE data_origin = 'LIVE_OTHER' OR mmsi IN (SELECT mmsi FROM vessel WHERE data_origin = 'LIVE_OTHER');
--rollback DELETE FROM vessel_position WHERE data_origin = 'LIVE_OTHER';
--rollback DELETE FROM vessel WHERE data_origin = 'LIVE_OTHER';
--rollback ALTER TABLE vessel DROP CONSTRAINT vessel_position_source_check, DROP CONSTRAINT vessel_data_origin_check, DROP COLUMN position_source, ADD CONSTRAINT vessel_data_origin_check CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL'));
--rollback ALTER TABLE vessel_position DROP CONSTRAINT vessel_position_position_source_check, DROP CONSTRAINT vessel_position_data_origin_check, DROP COLUMN position_source, ADD CONSTRAINT vessel_position_data_origin_check CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL'));
--rollback ALTER TABLE voyage DROP CONSTRAINT voyage_position_source_check, DROP CONSTRAINT voyage_data_origin_check, DROP COLUMN position_source, ADD CONSTRAINT voyage_data_origin_check CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL'));
--rollback ALTER TABLE risk_score DROP CONSTRAINT risk_score_position_source_check, DROP CONSTRAINT risk_score_data_origin_check, DROP COLUMN position_source, ADD CONSTRAINT risk_score_data_origin_check CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL'));

--changeset shipradar:0024-2 splitStatements:false rollbackSplitStatements:false
--comment: Positions from Open Waters AIS are stored once per 5 minutes and kept for 72 hours. All others keep the retention that the caller asks for
CREATE OR REPLACE FUNCTION fn_purge_old_positions(hours integer DEFAULT 48) RETURNS bigint LANGUAGE plpgsql AS $$
DECLARE
    deleted bigint;
BEGIN
    IF hours IS NULL OR hours < 1 THEN
        RAISE EXCEPTION 'hours must be at least 1';
    END IF;
    DELETE FROM vessel_position WHERE ts < now() - make_interval(hours => hours)
        AND (data_origin <> 'LIVE_OTHER' OR ts < now() - interval '72 hours');
    GET DIAGNOSTICS deleted = ROW_COUNT;
    RETURN deleted;
END
$$;
--rollback CREATE OR REPLACE FUNCTION fn_purge_old_positions(hours integer DEFAULT 48) RETURNS bigint LANGUAGE plpgsql AS $$
--rollback DECLARE
--rollback     deleted bigint;
--rollback BEGIN
--rollback     IF hours IS NULL OR hours < 1 THEN
--rollback         RAISE EXCEPTION 'hours must be at least 1';
--rollback     END IF;
--rollback     DELETE FROM vessel_position WHERE ts < now() - make_interval(hours => hours);
--rollback     GET DIAGNOSTICS deleted = ROW_COUNT;
--rollback     RETURN deleted;
--rollback END
--rollback $$;

--changeset shipradar:0024-3
--comment: These views feed CSV files, BI tools and generated SQL. The positions of Open Waters AIS may be shown in the app, but not passed on
CREATE OR REPLACE VIEW reporting.v_vessel_latest AS
SELECT mmsi, coalesce(name, 'MMSI ' || mmsi) AS vessel_name, ship_type, length_m, destination_raw AS reported_destination,
       reported_eta, CASE WHEN position_origin <> 'LIVE_OTHER' THEN lat END AS lat,
       CASE WHEN position_origin <> 'LIVE_OTHER' THEN lon END AS lon,
       CASE WHEN position_origin <> 'LIVE_OTHER' THEN sog END AS speed_knots,
       CASE WHEN position_origin <> 'LIVE_OTHER' THEN cog END AS course_degrees, ts AS last_seen_at,
       risk_score::numeric AS risk_score, risk_level,
       reporting.least_real(ARRAY[data_origin, position_origin, risk_origin]) AS data_origin
FROM public.v_vessel_latest WHERE ts IS NOT NULL;
CREATE OR REPLACE VIEW reporting.v_risk_flat AS
SELECT l.mmsi, coalesce(l.name, 'MMSI ' || l.mmsi) AS vessel_name, l.ship_type,
       CASE WHEN l.position_origin <> 'LIVE_OTHER' THEN l.lat END AS lat, CASE WHEN l.position_origin <> 'LIVE_OTHER' THEN l.lon END AS lon, l.ts,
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
COMMENT ON COLUMN reporting.v_vessel_latest.lat IS 'Null for ships from Open Waters AIS, whose positions may not be passed on';
COMMENT ON COLUMN reporting.v_risk_flat.lat IS 'Null for ships from Open Waters AIS, whose positions may not be passed on';
--rollback CREATE OR REPLACE VIEW reporting.v_risk_flat AS
--rollback SELECT l.mmsi, coalesce(l.name, 'MMSI ' || l.mmsi) AS vessel_name, l.ship_type, l.lat, l.lon, l.ts,
--rollback        y.dest_locode, p.name AS dest_name, coalesce(y.reported_eta, l.reported_eta) AS reported_eta,
--rollback        CASE WHEN y.dest_locode IS NOT NULL THEN public.fn_vessel_time(l.data_origin, l.scored_at) + l.eta_hours * interval '1 hour' END AS predicted_eta,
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
--rollback CREATE OR REPLACE VIEW reporting.v_vessel_latest AS
--rollback SELECT mmsi, coalesce(name, 'MMSI ' || mmsi) AS vessel_name, ship_type, length_m, destination_raw AS reported_destination,
--rollback        reported_eta, lat, lon, sog AS speed_knots, cog AS course_degrees, ts AS last_seen_at,
--rollback        risk_score::numeric AS risk_score, risk_level,
--rollback        reporting.least_real(ARRAY[data_origin, position_origin, risk_origin]) AS data_origin
--rollback FROM public.v_vessel_latest WHERE ts IS NOT NULL;
--rollback COMMENT ON COLUMN reporting.v_risk_flat.lat IS NULL;
--rollback COMMENT ON COLUMN reporting.v_vessel_latest.lat IS NULL;

--changeset shipradar:0024-4
--comment: The simulator stops a ship where live ones are heard. After an hour on its own clock it leaves the map, instead of lying still for a day. The longest simulated radio silence is 40 minutes
CREATE OR REPLACE VIEW v_vessel_latest AS
SELECT v.mmsi, v.imo, v.name, v.call_sign, v.ship_type, v.length_m, v.width_m, v.draught_m, v.destination_raw,
       v.reported_eta, v.data_origin, v.last_seen_at,
       p.ts, p.lat, p.lon, p.sog, p.cog, p.heading, p.nav_status, p.geom, p.data_origin AS position_origin,
       r.scored_at, r.risk_score, r.risk_level, r.components, r.top_reason, r.eta_hours, r.delay_hours,
       r.anomaly_flag, r.anomaly_reasons, r.scorer, r.model_version, r.data_origin AS risk_origin,
       r.eta_reasons, r.eta_model_origin
FROM vessel v
LEFT JOIN LATERAL (
    SELECT * FROM vessel_position
    WHERE mmsi = v.mmsi AND ts > now() - interval '24 hours' ORDER BY ts DESC LIMIT 1
) p ON p.data_origin <> 'SIMULATED'
    OR fn_vessel_time('SIMULATED', now()) - fn_vessel_time('SIMULATED', p.ts) < interval '1 hour'
LEFT JOIN LATERAL (
    SELECT * FROM risk_score
    WHERE mmsi = v.mmsi AND scored_at > now() - interval '24 hours' ORDER BY scored_at DESC LIMIT 1
) r ON true;
COMMENT ON VIEW v_vessel_latest IS 'Every vessel with its latest position and score. Both are null when older than 24 hours, the position of a simulated vessel after an hour on its clock';
--rollback CREATE OR REPLACE VIEW v_vessel_latest AS
--rollback SELECT v.mmsi, v.imo, v.name, v.call_sign, v.ship_type, v.length_m, v.width_m, v.draught_m, v.destination_raw,
--rollback        v.reported_eta, v.data_origin, v.last_seen_at,
--rollback        p.ts, p.lat, p.lon, p.sog, p.cog, p.heading, p.nav_status, p.geom, p.data_origin AS position_origin,
--rollback        r.scored_at, r.risk_score, r.risk_level, r.components, r.top_reason, r.eta_hours, r.delay_hours,
--rollback        r.anomaly_flag, r.anomaly_reasons, r.scorer, r.model_version, r.data_origin AS risk_origin,
--rollback        r.eta_reasons, r.eta_model_origin
--rollback FROM vessel v
--rollback LEFT JOIN LATERAL (
--rollback     SELECT ts, lat, lon, sog, cog, heading, nav_status, geom, data_origin FROM vessel_position
--rollback     WHERE mmsi = v.mmsi AND ts > now() - interval '24 hours' ORDER BY ts DESC LIMIT 1
--rollback ) p ON true
--rollback LEFT JOIN LATERAL (
--rollback     SELECT scored_at, risk_score, risk_level, components, top_reason, eta_hours, delay_hours, anomaly_flag, anomaly_reasons, scorer, model_version, data_origin, eta_reasons, eta_model_origin FROM risk_score
--rollback     WHERE mmsi = v.mmsi AND scored_at > now() - interval '24 hours' ORDER BY scored_at DESC LIMIT 1
--rollback ) r ON true;
--rollback COMMENT ON VIEW v_vessel_latest IS 'Every vessel with its latest position and score. Both are null when older than 24 hours';
