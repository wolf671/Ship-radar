--liquibase formatted sql

--changeset shipradar:0002-1 splitStatements:false
--comment: Keeps updated_at correct no matter which client writes the row
CREATE FUNCTION fn_set_updated_at() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.updated_at := now();
    RETURN NEW;
END
$$;
--rollback DROP FUNCTION fn_set_updated_at();
