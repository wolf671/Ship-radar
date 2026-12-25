--liquibase formatted sql

--changeset shipradar:0004-1
--comment: Reference data, so it has a source instead of data_origin
CREATE TABLE port (
    locode        text PRIMARY KEY CHECK (locode ~ '^[A-Z]{2}[A-Z2-9]{3}$'),
    name          text NOT NULL,
    country       text NOT NULL CHECK (country ~ '^[A-Z]{2}$'),
    lat           double precision NOT NULL CHECK (lat BETWEEN -90 AND 90),
    lon           double precision NOT NULL CHECK (lon BETWEEN -180 AND 180),
    geom          geography(Point, 4326) GENERATED ALWAYS AS (ST_SetSRID(ST_MakePoint(lon, lat), 4326)::geography) STORED,
    portwatch_id  text,
    wpi_number    integer,
    is_demo_focus boolean NOT NULL DEFAULT false,
    source        text NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now()
);
COMMENT ON TABLE port IS 'Ports by UN/LOCODE (reference data)';
COMMENT ON COLUMN port.country IS 'ISO 3166-1 alpha-2';
COMMENT ON COLUMN port.wpi_number IS 'World Port Index number';
CREATE INDEX ix_port_geom ON port USING gist (geom);
CREATE TRIGGER trg_port_updated_at BEFORE UPDATE ON port FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();
--rollback DROP TABLE port;

--changeset shipradar:0004-2
--comment: Waiting areas, used to count vessels waiting for a port
CREATE TABLE anchorage (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    port_locode text NOT NULL REFERENCES port,
    name        text NOT NULL,
    geom        geography(Polygon, 4326) NOT NULL,
    source      text NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (port_locode, name)
);
COMMENT ON TABLE anchorage IS 'Waiting areas per port (reference data). See source for whether an area is only approximate';
CREATE INDEX ix_anchorage_geom ON anchorage USING gist (geom);
CREATE TRIGGER trg_anchorage_updated_at BEFORE UPDATE ON anchorage FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();
--rollback DROP TABLE anchorage;

--changeset shipradar:0004-3
--comment: Narrow passages whose disruption affects many vessels
CREATE TABLE chokepoint (
    id           text PRIMARY KEY CHECK (id ~ '^[a-z_]+$'),
    name         text NOT NULL,
    portwatch_id text,
    lat          double precision NOT NULL CHECK (lat BETWEEN -90 AND 90),
    lon          double precision NOT NULL CHECK (lon BETWEEN -180 AND 180),
    radius_km    double precision NOT NULL CHECK (radius_km > 0),
    source       text NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now()
);
COMMENT ON TABLE chokepoint IS 'Narrow passages as a centre and radius (reference data)';
CREATE TRIGGER trg_chokepoint_updated_at BEFORE UPDATE ON chokepoint FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();
--rollback DROP TABLE chokepoint;
