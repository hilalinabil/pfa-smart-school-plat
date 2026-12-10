-- Audit Service schema (audit_db). Owned by this service only (README §5).

-- Append-only record of every domain event of the audited topics. One row per event (eventId is
-- unique: a redelivered event is ignored). Never updated or deleted by the application: the
-- trigger below refuses it, so even a bug cannot rewrite history.
CREATE TABLE audit_log (
    id              UUID PRIMARY KEY,
    event_id        UUID          NOT NULL UNIQUE,
    event_type      VARCHAR(100)  NOT NULL,
    event_version   INT           NOT NULL,
    source_topic    VARCHAR(100)  NOT NULL,
    producer        VARCHAR(100),
    actor_id        UUID,                       -- who did it; null for system actions
    subject_type    VARCHAR(40)   NOT NULL,     -- USER, ROLE, DOCUMENT, CONVERSATION, REQUEST
    subject_id      VARCHAR(100),               -- the message key (aggregate ID)
    department_code VARCHAR(50),                -- when the event belongs to a department
    correlation_id  VARCHAR(100),
    occurred_at     TIMESTAMPTZ   NOT NULL,
    recorded_at     TIMESTAMPTZ   NOT NULL,
    details         JSONB         NOT NULL      -- the event payload, without secret-looking fields
);
CREATE INDEX ix_audit_occurred ON audit_log (occurred_at DESC);
CREATE INDEX ix_audit_actor ON audit_log (actor_id, occurred_at DESC);
CREATE INDEX ix_audit_subject ON audit_log (subject_id, occurred_at DESC);
CREATE INDEX ix_audit_department ON audit_log (department_code, occurred_at DESC);
CREATE INDEX ix_audit_type ON audit_log (event_type, occurred_at DESC);

CREATE FUNCTION audit_log_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_log is append-only (% refused)', TG_OP;
END;
$$;

CREATE TRIGGER trg_audit_log_append_only
    BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION audit_log_append_only();

CREATE TRIGGER trg_audit_log_no_truncate
    BEFORE TRUNCATE ON audit_log
    FOR EACH STATEMENT EXECUTE FUNCTION audit_log_append_only();
