-- Reporting read models (README §4.6). Built only from domain events; never the source of truth.
-- Rows can arrive in any order across topics, so every table accepts partial rows (upserts).

-- Events already applied (redeliveries are skipped).
CREATE TABLE processed_event (
    event_id     UUID        PRIMARY KEY,
    topic        VARCHAR(100) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL
);

-- One row per administrative request (request.events).
CREATE TABLE request_fact (
    request_id      UUID         PRIMARY KEY,
    reference       VARCHAR(40),
    type_code       VARCHAR(100),
    type_label      VARCHAR(200),
    department_code VARCHAR(100),
    status          VARCHAR(40)  NOT NULL,
    assignee_id     UUID,
    submitted_at    TIMESTAMPTZ,
    decided_at      TIMESTAMPTZ,              -- first APPROVED or REJECTED
    finished_at     TIMESTAMPTZ,              -- REJECTED, CLOSED or CANCELLED
    updated_at      TIMESTAMPTZ  NOT NULL
);
CREATE INDEX request_fact_department ON request_fact (department_code);
CREATE INDEX request_fact_submitted ON request_fact (submitted_at);

-- One row per user (user.events for the profile, identity.events for the account status).
CREATE TABLE user_fact (
    user_id         UUID         PRIMARY KEY,
    user_type       VARCHAR(20),
    department_code VARCHAR(100),
    account_status  VARCHAR(30),
    registered_at   TIMESTAMPTZ,
    updated_at      TIMESTAMPTZ  NOT NULL
);
CREATE INDEX user_fact_department ON user_fact (department_code);

-- One row per document (document.events, document.processing.results).
CREATE TABLE document_fact (
    document_id     UUID         PRIMARY KEY,
    category_code   VARCHAR(100),
    visibility      VARCHAR(20),
    department_code VARCHAR(100),
    current_version INTEGER      NOT NULL DEFAULT 0,
    indexing_status VARCHAR(20),              -- PENDING, INDEXED, FAILED
    indexing_status_at TIMESTAMPTZ,           -- time of the event that set it (late events never win)
    deleted         BOOLEAN      NOT NULL DEFAULT FALSE,
    uploaded_at     TIMESTAMPTZ,
    updated_at      TIMESTAMPTZ  NOT NULL
);
CREATE INDEX document_fact_department ON document_fact (department_code);

-- One row per assistant answer (assistant.events). No question text: only what statistics need.
CREATE TABLE assistant_answer (
    answer_id     UUID        PRIMARY KEY,
    user_id       UUID,
    answer_status VARCHAR(20) NOT NULL,       -- ANSWERED, NO_CONTEXT
    latency_ms    INTEGER,
    citation_count INTEGER,
    answered_at   TIMESTAMPTZ NOT NULL
);
CREATE INDEX assistant_answer_at ON assistant_answer (answered_at);
