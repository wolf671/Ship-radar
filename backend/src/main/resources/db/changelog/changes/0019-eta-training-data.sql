--liquibase formatted sql

--changeset shipradar:0019-1
--comment: Training data for the ETA model. Positions are deleted after 48 hours, so the features of live vessels are kept once an hour until the arrival is known
CREATE TABLE eta_sample (
    mmsi        integer     NOT NULL,
    sampled_at  timestamptz NOT NULL,
    dest_locode text        NOT NULL,
    features    jsonb       NOT NULL,
    agent_eta   timestamptz,
    data_origin text        NOT NULL CHECK (data_origin IN
        ('LIVE_DIGITRAFFIC', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL')),
    PRIMARY KEY (mmsi, sampled_at)
);
COMMENT ON TABLE eta_sample IS 'Hourly features of live vessels under way to a known port, for training the ETA model';
COMMENT ON COLUMN eta_sample.features IS 'VesselFeatures of contracts/ml-api.yaml, as ml would have received them';
COMMENT ON COLUMN eta_sample.agent_eta IS 'ETA of the open port call at that moment. port_call only keeps the newest one';
--rollback DROP TABLE eta_sample;

--changeset shipradar:0019-2
--comment: The training scripts read what they need and nothing else. Backend gives the role a login when ML_READER_PASSWORD is set
GRANT SELECT ON eta_sample TO ml_reader;
GRANT SELECT (id, port_locode, mmsi, imo, eta, ata) ON port_call TO ml_reader;
GRANT SELECT (mmsi, imo) ON vessel TO ml_reader;
ALTER ROLE ml_reader SET default_transaction_read_only = on;
ALTER ROLE ml_reader SET statement_timeout = '60s';
--rollback ALTER ROLE ml_reader RESET ALL;
--rollback REVOKE SELECT (mmsi, imo) ON vessel FROM ml_reader;
--rollback REVOKE SELECT (id, port_locode, mmsi, imo, eta, ata) ON port_call FROM ml_reader;
--rollback REVOKE SELECT ON eta_sample FROM ml_reader;
