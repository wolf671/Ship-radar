--liquibase formatted sql

--changeset shipradar:0006-1
--comment: Outside events that can raise risk, in one shape for all providers
CREATE TABLE signal_event (
    id                 bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    type               text NOT NULL CHECK (type IN ('WEATHER', 'DISASTER', 'NEWS', 'CHOKEPOINT', 'CONGESTION')),
    source             text NOT NULL,
    external_id        text NOT NULL,
    severity           double precision NOT NULL CHECK (severity BETWEEN 0 AND 1),
    title              text NOT NULL,
    lat                double precision CHECK (lat BETWEEN -90 AND 90),
    lon                double precision CHECK (lon BETWEEN -180 AND 180),
    geom               geography(Point, 4326) GENERATED ALWAYS AS (ST_SetSRID(ST_MakePoint(lon, lat), 4326)::geography) STORED,
    related_locode     text,
    related_chokepoint text REFERENCES chokepoint,
    valid_from         timestamptz,
    valid_to           timestamptz,
    payload            jsonb,
    data_origin        text NOT NULL CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'LIVE_OTHER', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL')),
    created_at         timestamptz NOT NULL DEFAULT now(),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    UNIQUE (source, external_id),
    CHECK (valid_to >= valid_from)
);
COMMENT ON TABLE signal_event IS 'Weather, disaster, news, chokepoint and congestion events';
COMMENT ON COLUMN signal_event.source IS 'Provider name';
COMMENT ON COLUMN signal_event.severity IS '0 is none, 1 is the most severe';
CREATE INDEX ix_signal_event_geom ON signal_event USING gist (geom);
CREATE INDEX ix_signal_event_type ON signal_event (type, valid_from);
CREATE TRIGGER trg_signal_event_updated_at BEFORE UPDATE ON signal_event FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();
--rollback DROP TABLE signal_event;

--changeset shipradar:0006-2
--comment: Daily waiting figures per port, the input for the congestion index
CREATE TABLE port_congestion_daily (
    port_locode       text NOT NULL REFERENCES port,
    day               date NOT NULL,
    vessels_waiting   integer CHECK (vessels_waiting >= 0),
    median_wait_hours double precision CHECK (median_wait_hours >= 0),
    portwatch_calls   integer CHECK (portwatch_calls >= 0),
    source            text NOT NULL,
    data_origin       text NOT NULL CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'LIVE_OTHER', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL')),
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (port_locode, day)
);
COMMENT ON TABLE port_congestion_daily IS 'Congestion per port and day';
COMMENT ON COLUMN port_congestion_daily.source IS 'Provider name';
CREATE TRIGGER trg_port_congestion_daily_updated_at BEFORE UPDATE ON port_congestion_daily FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();
--rollback DROP TABLE port_congestion_daily;
