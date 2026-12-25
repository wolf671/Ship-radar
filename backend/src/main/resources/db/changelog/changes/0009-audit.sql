--liquibase formatted sql

--changeset shipradar:0009-1
--comment: Who changed what. The actor falls back to the database user for changes made outside backend.
CREATE TABLE audit_log (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    table_name     text NOT NULL,
    row_pk         text NOT NULL,
    operation      text NOT NULL CHECK (operation IN ('I', 'U', 'D')),
    changed_at     timestamptz NOT NULL DEFAULT now(),
    changed_by     text NOT NULL DEFAULT coalesce(nullif(current_setting('app.user', true), ''), session_user),
    old_data       jsonb,
    new_data       jsonb,
    changed_fields text[]
);
COMMENT ON TABLE audit_log IS 'Change history, written only by fn_audit';
COMMENT ON COLUMN audit_log.changed_by IS 'app.user of the transaction, otherwise the database user';
CREATE INDEX ix_audit_log_row ON audit_log (table_name, row_pk, changed_at);
--rollback DROP TABLE audit_log;

--changeset shipradar:0009-2 splitStatements:false
--comment: Generic audit trigger. Its argument is the primary key column of the audited table.
CREATE FUNCTION fn_audit() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    old_row jsonb;
    new_row jsonb;
    changed text[];
BEGIN
    IF TG_OP <> 'INSERT' THEN old_row := to_jsonb(OLD); END IF;
    IF TG_OP <> 'DELETE' THEN new_row := to_jsonb(NEW); END IF;
    IF TG_OP = 'UPDATE' THEN
        SELECT array_agg(n.key ORDER BY n.key) INTO changed
        FROM jsonb_each(new_row) n
        WHERE n.key <> 'updated_at' AND n.value IS DISTINCT FROM old_row -> n.key;
        IF changed IS NULL THEN RETURN NULL; END IF;
    END IF;
    INSERT INTO audit_log (table_name, row_pk, operation, old_data, new_data, changed_fields)
    VALUES (TG_TABLE_NAME, coalesce(new_row, old_row) ->> TG_ARGV[0], left(TG_OP, 1), old_row, new_row, changed);
    RETURN NULL;
END
$$;
--rollback DROP FUNCTION fn_audit();

--changeset shipradar:0009-3
--comment: Audit low-volume tables. AIS updates vessel all the time, so only meaningful changes to it are kept.
CREATE TRIGGER trg_vessel_audit AFTER UPDATE ON vessel FOR EACH ROW
    WHEN ((OLD.name, OLD.imo, OLD.destination_raw, OLD.reported_eta, OLD.draught_m)
        IS DISTINCT FROM (NEW.name, NEW.imo, NEW.destination_raw, NEW.reported_eta, NEW.draught_m))
    EXECUTE FUNCTION fn_audit('mmsi');
CREATE TRIGGER trg_vessel_audit_delete AFTER DELETE ON vessel FOR EACH ROW EXECUTE FUNCTION fn_audit('mmsi');
CREATE TRIGGER trg_voyage_audit AFTER INSERT OR UPDATE OR DELETE ON voyage FOR EACH ROW EXECUTE FUNCTION fn_audit('id');
CREATE TRIGGER trg_port_audit AFTER INSERT OR UPDATE OR DELETE ON port FOR EACH ROW EXECUTE FUNCTION fn_audit('locode');
CREATE TRIGGER trg_chokepoint_audit AFTER INSERT OR UPDATE OR DELETE ON chokepoint FOR EACH ROW EXECUTE FUNCTION fn_audit('id');
CREATE TRIGGER trg_app_config_audit AFTER INSERT OR UPDATE OR DELETE ON app_config FOR EACH ROW EXECUTE FUNCTION fn_audit('key');
--rollback DROP TRIGGER trg_app_config_audit ON app_config;
--rollback DROP TRIGGER trg_chokepoint_audit ON chokepoint;
--rollback DROP TRIGGER trg_port_audit ON port;
--rollback DROP TRIGGER trg_voyage_audit ON voyage;
--rollback DROP TRIGGER trg_vessel_audit_delete ON vessel;
--rollback DROP TRIGGER trg_vessel_audit ON vessel;
