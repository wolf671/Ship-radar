--liquibase formatted sql

--changeset shipradar:0011-1 splitStatements:false
--comment: Read-only roles. No login and no grants yet: phases 9 and 10 add them together with their views.
DO $$
BEGIN
    -- Roles belong to the whole server, so another database may have created them already
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'ml_reader') THEN
        CREATE ROLE ml_reader NOLOGIN;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'app_readonly') THEN
        CREATE ROLE app_readonly NOLOGIN;
    END IF;
END
$$;
ALTER ROLE app_readonly SET statement_timeout = '5s';
-- A session can switch this off again. The real protection is granting nothing but SELECT.
ALTER ROLE app_readonly SET default_transaction_read_only = on;
--rollback DROP ROLE IF EXISTS app_readonly;
--rollback DROP ROLE IF EXISTS ml_reader;
