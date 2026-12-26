--liquibase formatted sql

--changeset shipradar:0022-1
--comment: Shows how far the predicted arrivals were off. A live ship arrives when its port says so, as in the training data. AIS would already count the anchorage, before the queue
CREATE VIEW reporting.v_eta_accuracy AS
WITH arrival AS MATERIALIZED (
    SELECT DISTINCT v.mmsi, c.port_locode, c.ata AS arrived_at, c.data_origin
    FROM public.port_call c JOIN public.vessel v ON v.mmsi = c.mmsi OR c.mmsi IS NULL AND v.imo = c.imo
    WHERE c.ata > now() - interval '7 days' AND c.ata <= now()
    UNION ALL
    -- No port reports the arrival of a simulated ship
    SELECT mmsi, dest_locode, actual_arrival, data_origin FROM public.voyage
    WHERE status = 'ARRIVED' AND actual_arrival > now() - interval '7 days' AND data_origin <> 'LIVE_DIGITRAFFIC'
)
SELECT a.mmsi, coalesce(v.name, 'MMSI ' || a.mmsi) AS vessel_name, a.port_locode, p.name AS port_name, a.arrived_at, h.hours_before,
       s.scored_at AS predicted_at, x.predicted_arrival, x.reported_arrival,
       round(extract(epoch FROM x.predicted_arrival - a.arrived_at) / 3600, 1) AS model_error_hours,
       round(extract(epoch FROM x.reported_arrival - a.arrived_at) / 3600, 1) AS reported_error_hours,
       s.model_version, reporting.least_real(ARRAY[a.data_origin, s.data_origin]) AS data_origin, s.eta_model_origin
FROM arrival a
JOIN public.vessel v ON v.mmsi = a.mmsi
JOIN public.port p ON p.locode = a.port_locode
CROSS JOIN (VALUES (3), (6), (12), (24)) h (hours_before)
JOIN LATERAL (
    SELECT * FROM public.risk_score r
    WHERE r.mmsi = a.mmsi AND r.eta_model_origin IS NOT NULL AND r.delay_hours IS NOT NULL
      AND r.scored_at BETWEEN a.arrived_at - (h.hours_before + 1) * interval '1 hour' AND a.arrived_at - h.hours_before * interval '1 hour'
    ORDER BY r.scored_at DESC LIMIT 1
) s ON true
CROSS JOIN LATERAL (
    SELECT s.scored_at + s.eta_hours * interval '1 hour' AS predicted_arrival,
           s.scored_at + (s.eta_hours - s.delay_hours) * interval '1 hour' AS reported_arrival
) x
-- The prediction was for this port, and for this visit
WHERE a.port_locode = (SELECT y.dest_locode FROM public.voyage y WHERE y.mmsi = a.mmsi AND y.started_at <= s.scored_at
                       ORDER BY y.started_at DESC LIMIT 1)
  AND NOT EXISTS (SELECT FROM arrival e WHERE e.mmsi = a.mmsi AND e.port_locode = a.port_locode
                  AND e.arrived_at > s.scored_at AND e.arrived_at < a.arrived_at);
COMMENT ON VIEW reporting.v_eta_accuracy IS 'How far predictions of the arrival model were off, 3, 6, 12 and 24 hours before each arrival of the last 7 days. Simulated ships never queue, so their rows do not measure the model';
COMMENT ON COLUMN reporting.v_eta_accuracy.arrived_at IS 'From the port for live ships. Otherwise when the ship reached the port or its anchorage';
COMMENT ON COLUMN reporting.v_eta_accuracy.reported_arrival IS 'What the crew reported at the time of the prediction';
COMMENT ON COLUMN reporting.v_eta_accuracy.model_error_hours IS 'Positive means that the ship arrived earlier than predicted';
COMMENT ON COLUMN reporting.v_eta_accuracy.reported_error_hours IS 'The same for the arrival that the crew reported';
GRANT SELECT ON reporting.v_eta_accuracy TO ml_reader, app_readonly, bi_reader;
--rollback DROP VIEW reporting.v_eta_accuracy;
