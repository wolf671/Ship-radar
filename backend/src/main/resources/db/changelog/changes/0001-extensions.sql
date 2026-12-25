--liquibase formatted sql

--changeset shipradar:0001-1
--comment: pgcrypto for hashing and random values. PostGIS was enabled by 001-postgis.
CREATE EXTENSION IF NOT EXISTS pgcrypto;
--rollback DROP EXTENSION IF EXISTS pgcrypto;
