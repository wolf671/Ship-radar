--liquibase formatted sql

--changeset shipradar:0008-1
--comment: Settings that can change without a new release. Audited, so never store secrets here.
CREATE TABLE app_config (
    key         text PRIMARY KEY,
    value       jsonb NOT NULL,
    description text,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
COMMENT ON TABLE app_config IS 'Runtime settings. No secrets: every change is copied to audit_log';
CREATE TRIGGER trg_app_config_updated_at BEFORE UPDATE ON app_config FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();
--rollback DROP TABLE app_config;

--changeset shipradar:0008-2
--comment: Shows whether each provider is still delivering data
CREATE TABLE data_source_status (
    source           text PRIMARY KEY,
    last_success_at  timestamptz,
    last_error_at    timestamptz,
    last_error       text,
    records_last_run integer CHECK (records_last_run >= 0),
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now()
);
COMMENT ON TABLE data_source_status IS 'Last result per provider';
CREATE TRIGGER trg_data_source_status_updated_at BEFORE UPDATE ON data_source_status FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();
--rollback DROP TABLE data_source_status;
