--liquibase formatted sql

--changeset shipradar:0010-1 splitStatements:false
--comment: Keeps position history small. Returns the number of deleted rows.
CREATE FUNCTION fn_purge_old_positions(hours integer DEFAULT 48) RETURNS bigint LANGUAGE plpgsql AS $$
DECLARE
    deleted bigint;
BEGIN
    IF hours IS NULL OR hours < 1 THEN
        RAISE EXCEPTION 'hours must be at least 1';
    END IF;
    DELETE FROM vessel_position WHERE ts < now() - make_interval(hours => hours);
    GET DIAGNOSTICS deleted = ROW_COUNT;
    RETURN deleted;
END
$$;
--rollback DROP FUNCTION fn_purge_old_positions(integer);
