--liquibase formatted sql

--changeset shipradar:0003-1
--comment: Latest known static and voyage data per vessel. LIVE_OTHER is not allowed because there is no provider column.
CREATE TABLE vessel (
    mmsi            integer PRIMARY KEY CHECK (mmsi BETWEEN 1 AND 999999999),
    imo             integer,
    name            text,
    call_sign       text,
    ship_type       integer,
    length_m        double precision CHECK (length_m >= 0),
    width_m         double precision CHECK (width_m >= 0),
    draught_m       double precision CHECK (draught_m >= 0),
    destination_raw text,
    reported_eta    timestamptz,
    data_origin     text NOT NULL CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL')),
    last_seen_at    timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now()
);
COMMENT ON TABLE vessel IS 'Latest known data per vessel';
COMMENT ON COLUMN vessel.destination_raw IS 'AIS free text typed by the crew';
CREATE TRIGGER trg_vessel_updated_at BEFORE UPDATE ON vessel FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();
--rollback DROP TABLE vessel;

--changeset shipradar:0003-2
--comment: Position history. High volume, so no foreign key, audit or updated_at.
CREATE TABLE vessel_position (
    id          bigserial PRIMARY KEY,
    mmsi        integer NOT NULL,
    ts          timestamptz NOT NULL,
    lat         double precision NOT NULL CHECK (lat BETWEEN -90 AND 90),
    lon         double precision NOT NULL CHECK (lon BETWEEN -180 AND 180),
    sog         double precision CHECK (sog >= 0),
    cog         double precision CHECK (cog >= 0 AND cog < 360),
    heading     integer CHECK (heading BETWEEN 0 AND 359),
    nav_status  integer CHECK (nav_status BETWEEN 0 AND 15),
    data_origin text NOT NULL CHECK (data_origin IN ('LIVE_DIGITRAFFIC', 'REPLAY', 'SIMULATED', 'SYNTHETIC', 'PAID_TRIAL')),
    geom        geography(Point, 4326) GENERATED ALWAYS AS (ST_SetSRID(ST_MakePoint(lon, lat), 4326)::geography) STORED,
    UNIQUE (mmsi, ts)
);
COMMENT ON TABLE vessel_position IS 'Position history, trimmed by fn_purge_old_positions';
COMMENT ON COLUMN vessel_position.sog IS 'Knots. Null when AIS sends 102.3 (not available)';
COMMENT ON COLUMN vessel_position.cog IS 'Degrees. Null when AIS sends 360 (not available)';
COMMENT ON COLUMN vessel_position.heading IS 'Degrees. Null when AIS sends 511 (not available)';
CREATE INDEX ix_vessel_position_ts ON vessel_position USING brin (ts);
CREATE INDEX ix_vessel_position_geom ON vessel_position USING gist (geom);
--rollback DROP TABLE vessel_position;
