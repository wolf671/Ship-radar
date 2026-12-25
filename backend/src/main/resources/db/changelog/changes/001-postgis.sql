--liquibase formatted sql

--changeset shipradar:001-postgis
CREATE EXTENSION IF NOT EXISTS postgis;
--rollback empty
