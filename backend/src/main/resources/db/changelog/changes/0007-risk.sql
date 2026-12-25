--liquibase formatted sql

--changeset shipradar:0007-1
--comment: Score history. Rows are only ever inserted, so there is no updated_at.
CREATE TABLE risk_score (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    mmsi            integer NOT NULL REFERENCES vessel,
    scored_at       timestamptz NOT NULL,
    risk_score      double precision NOT NULL CHECK (risk_score BETWEEN 0 AND 100),
    risk_level      text NOT NULL CHECK (risk_level IN ('LOW', 'MEDIUM', 'HIGH')),
    components      jsonb NOT NULL,
    top_reason      text NOT NULL,
    eta_hours       double precision CHECK (eta_hours >= 0),
    delay_hours     double precision,
    anomaly_flag    boolean NOT NULL,
    anomaly_reasons jsonb NOT NULL,
    scorer          text NOT NULL CHECK (scorer IN ('RULE', 'ML', 'RULE_FALLBACK')),
    model_version   text NOT NULL,
    data_origin     text NOT NULL CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL'))
);
COMMENT ON TABLE risk_score IS 'Score history: insert only, the newest row per vessel is the current score';
COMMENT ON COLUMN risk_score.delay_hours IS 'Negative means early';
CREATE INDEX ix_risk_score_mmsi ON risk_score (mmsi, scored_at DESC);
--rollback DROP TABLE risk_score;

--changeset shipradar:0007-2
--comment: Which models exist and what they were trained on
CREATE TABLE model_registry (
    version      text PRIMARY KEY,
    kind         text NOT NULL,
    trained_at   timestamptz,
    data_origin  text NOT NULL CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL')),
    metrics      jsonb,
    feature_list jsonb,
    notes        text,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now()
);
COMMENT ON TABLE model_registry IS 'Trained models';
COMMENT ON COLUMN model_registry.data_origin IS 'Least-real origin in the training data';
CREATE TRIGGER trg_model_registry_updated_at BEFORE UPDATE ON model_registry FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();
--rollback DROP TABLE model_registry;
