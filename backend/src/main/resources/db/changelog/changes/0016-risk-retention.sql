--liquibase formatted sql

--changeset shipradar:0016-1
--comment: Backend deletes scores older than 7 days every hour and needs to find them quickly
CREATE INDEX ix_risk_score_scored_at ON risk_score USING brin (scored_at);
--rollback DROP INDEX ix_risk_score_scored_at;
