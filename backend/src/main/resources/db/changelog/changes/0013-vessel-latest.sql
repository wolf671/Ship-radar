--liquibase formatted sql

--changeset shipradar:0013-1
--comment: One row per vessel with its latest position and score. Lateral lookups, because DISTINCT ON reads every row of the day
CREATE VIEW v_vessel_latest AS
SELECT v.mmsi, v.imo, v.name, v.call_sign, v.ship_type, v.length_m, v.width_m, v.draught_m, v.destination_raw,
       v.reported_eta, v.data_origin, v.last_seen_at,
       p.ts, p.lat, p.lon, p.sog, p.cog, p.heading, p.nav_status, p.geom, p.data_origin AS position_origin,
       r.scored_at, r.risk_score, r.risk_level, r.components, r.top_reason, r.eta_hours, r.delay_hours,
       r.anomaly_flag, r.anomaly_reasons, r.scorer, r.model_version, r.data_origin AS risk_origin
FROM vessel v
LEFT JOIN LATERAL (
    SELECT * FROM vessel_position
    WHERE mmsi = v.mmsi AND ts > now() - interval '24 hours' ORDER BY ts DESC LIMIT 1
) p ON true
LEFT JOIN LATERAL (
    SELECT * FROM risk_score
    WHERE mmsi = v.mmsi AND scored_at > now() - interval '24 hours' ORDER BY scored_at DESC LIMIT 1
) r ON true;
COMMENT ON VIEW v_vessel_latest IS 'Every vessel with its latest position and score. Both are null when older than 24 hours';
--rollback DROP VIEW v_vessel_latest;
