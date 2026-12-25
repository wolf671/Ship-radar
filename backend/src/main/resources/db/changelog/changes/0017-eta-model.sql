--liquibase formatted sql

--changeset shipradar:0017-1
--comment: Why the ETA model predicts its arrival time, and which data it learned from. The vessel panel shows both
ALTER TABLE risk_score
    ADD COLUMN eta_reasons jsonb NOT NULL DEFAULT '[]',
    ADD COLUMN eta_model_origin text CHECK (eta_model_origin IN
        ('LIVE_DIGITRAFFIC', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL'));
COMMENT ON COLUMN risk_score.eta_reasons IS 'Sentences from the SHAP values. Empty unless scorer is ML';
COMMENT ON COLUMN risk_score.eta_model_origin IS 'Origin of the training data of the ETA model. Null unless scorer is ML';
-- New columns can only be added at the end of an existing view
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
) p ON true
LEFT JOIN LATERAL (
    SELECT * FROM risk_score
    WHERE mmsi = v.mmsi AND scored_at > now() - interval '24 hours' ORDER BY scored_at DESC LIMIT 1
) r ON true;
--rollback DROP VIEW v_vessel_latest;
--rollback ALTER TABLE risk_score DROP COLUMN eta_model_origin, DROP COLUMN eta_reasons;
--rollback CREATE VIEW v_vessel_latest AS
--rollback SELECT v.mmsi, v.imo, v.name, v.call_sign, v.ship_type, v.length_m, v.width_m, v.draught_m, v.destination_raw,
--rollback        v.reported_eta, v.data_origin, v.last_seen_at,
--rollback        p.ts, p.lat, p.lon, p.sog, p.cog, p.heading, p.nav_status, p.geom, p.data_origin AS position_origin,
--rollback        r.scored_at, r.risk_score, r.risk_level, r.components, r.top_reason, r.eta_hours, r.delay_hours,
--rollback        r.anomaly_flag, r.anomaly_reasons, r.scorer, r.model_version, r.data_origin AS risk_origin
--rollback FROM vessel v
--rollback LEFT JOIN LATERAL (
--rollback     SELECT * FROM vessel_position
--rollback     WHERE mmsi = v.mmsi AND ts > now() - interval '24 hours' ORDER BY ts DESC LIMIT 1
--rollback ) p ON true
--rollback LEFT JOIN LATERAL (
--rollback     SELECT * FROM risk_score
--rollback     WHERE mmsi = v.mmsi AND scored_at > now() - interval '24 hours' ORDER BY scored_at DESC LIMIT 1
--rollback ) r ON true;
--rollback COMMENT ON VIEW v_vessel_latest IS 'Every vessel with its latest position and score. Both are null when older than 24 hours';
