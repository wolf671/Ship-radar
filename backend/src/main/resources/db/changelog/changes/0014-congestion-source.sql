--liquibase formatted sql

--changeset shipradar:0014-1
--comment: One row per source, so that simulated counts and real PortWatch figures never share a row and an origin
ALTER TABLE port_congestion_daily DROP CONSTRAINT port_congestion_daily_pkey, ADD PRIMARY KEY (port_locode, day, source);
COMMENT ON TABLE port_congestion_daily IS 'Congestion per port, day and source';
--rollback ALTER TABLE port_congestion_daily DROP CONSTRAINT port_congestion_daily_pkey, ADD PRIMARY KEY (port_locode, day);
--rollback COMMENT ON TABLE port_congestion_daily IS 'Congestion per port and day';
