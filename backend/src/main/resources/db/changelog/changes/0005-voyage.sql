--liquibase formatted sql

--changeset shipradar:0005-1
--comment: One trip of one vessel. Locodes have no foreign key because ships also use ports we do not list.
CREATE TABLE voyage (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    mmsi           integer NOT NULL REFERENCES vessel,
    origin_locode  text,
    dest_locode    text,
    started_at     timestamptz,
    reported_eta   timestamptz,
    predicted_eta  timestamptz,
    actual_arrival timestamptz,
    status         text NOT NULL CHECK (status IN ('UNDERWAY', 'ARRIVED', 'UNKNOWN')),
    data_origin    text NOT NULL CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL')),
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now()
);
COMMENT ON TABLE voyage IS 'Trips, with reported, predicted and actual arrival';
CREATE INDEX ix_voyage_mmsi ON voyage (mmsi, started_at);
CREATE TRIGGER trg_voyage_updated_at BEFORE UPDATE ON voyage FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();
--rollback DROP TABLE voyage;

--changeset shipradar:0005-2
--comment: Port call messages as providers send them. The vessel may be unknown to us, so there is no foreign key.
CREATE TABLE port_call (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source      text NOT NULL,
    source_id   text NOT NULL,
    mmsi        integer,
    imo         integer,
    port_locode text NOT NULL,
    eta         timestamptz,
    ata         timestamptz,
    etd         timestamptz,
    atd         timestamptz,
    eta_source  text,
    ata_source  text,
    raw         jsonb,
    data_origin text NOT NULL CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'LIVE_OTHER', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL')),
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (source, source_id)
);
COMMENT ON TABLE port_call IS 'Port calls per provider';
COMMENT ON COLUMN port_call.source IS 'Provider name';
CREATE INDEX ix_port_call_port ON port_call (port_locode, eta);
CREATE TRIGGER trg_port_call_updated_at BEFORE UPDATE ON port_call FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();
--rollback DROP TABLE port_call;
