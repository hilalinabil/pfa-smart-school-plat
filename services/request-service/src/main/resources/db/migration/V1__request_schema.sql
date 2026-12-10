-- Request Service schema (request_db). Owned by this service only (README §5).

-- Catalogue of request types students can submit (README §4.4 "a defined request type").
-- handling_department: the unit that processes this type (e.g. scolarite); null = the
-- requester's own department.
CREATE TABLE request_type (
    code                VARCHAR(50)  PRIMARY KEY,
    label               VARCHAR(150) NOT NULL,
    description         TEXT,
    handling_department VARCHAR(50),
    requires_attachment BOOLEAN      NOT NULL DEFAULT FALSE,
    active              BOOLEAN      NOT NULL DEFAULT TRUE,
    sort_order          INT          NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ  NOT NULL,
    updated_at          TIMESTAMPTZ  NOT NULL
);

-- Local copy of the people this service shows and checks (README §5 "local data copies"):
-- kept up to date from user.events and identity.events, never from runtime calls. The two
-- topics are not ordered with each other: an account status can arrive before the profile, so
-- the profile columns stay null until UserRegistered is seen.
CREATE TABLE user_directory (
    user_id         UUID PRIMARY KEY,
    email           VARCHAR(254),
    first_name      VARCHAR(100),
    last_name       VARCHAR(100),
    user_type       VARCHAR(20),
    department_code VARCHAR(50),
    account_status  VARCHAR(30)  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_user_directory_staff ON user_directory (department_code) WHERE user_type <> 'STUDENT';

CREATE SEQUENCE request_reference_seq;

CREATE TABLE admin_request (
    id              UUID PRIMARY KEY,
    reference       VARCHAR(20)  NOT NULL UNIQUE,      -- DEM-2026-000042, shown to people
    type_code       VARCHAR(50)  NOT NULL REFERENCES request_type (code),
    requester_id    UUID         NOT NULL,
    department_code VARCHAR(50),                        -- decides who may see and process it
    subject         VARCHAR(200) NOT NULL,
    description     TEXT         NOT NULL,
    status          VARCHAR(30)  NOT NULL,
    assignee_id     UUID,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    closed_at       TIMESTAMPTZ,                       -- reached a final status
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_request_status CHECK (status IN ('SUBMITTED', 'UNDER_REVIEW', 'NEED_MORE_INFORMATION',
        'APPROVED', 'REJECTED', 'CLOSED', 'CANCELLED'))
);
CREATE INDEX ix_request_requester ON admin_request (requester_id, created_at DESC);
CREATE INDEX ix_request_assignee ON admin_request (assignee_id, updated_at DESC);
CREATE INDEX ix_request_department ON admin_request (department_code, status, created_at DESC);
CREATE INDEX ix_request_status ON admin_request (status, created_at DESC);

-- Every status change, the first one (SUBMITTED) included. Append-only.
CREATE TABLE request_status_history (
    id          UUID PRIMARY KEY,
    request_id  UUID        NOT NULL REFERENCES admin_request (id) ON DELETE CASCADE,
    from_status VARCHAR(30),
    to_status   VARCHAR(30) NOT NULL,
    changed_by  UUID        NOT NULL,
    reason      TEXT,
    changed_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_history_request ON request_status_history (request_id, changed_at);

CREATE TABLE request_comment (
    id          UUID PRIMARY KEY,
    request_id  UUID        NOT NULL REFERENCES admin_request (id) ON DELETE CASCADE,
    author_id   UUID        NOT NULL,
    body        TEXT        NOT NULL,
    internal    BOOLEAN     NOT NULL,                   -- staff only: never shown to the requester
    created_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_comment_request ON request_comment (request_id, created_at);

-- Files in the request-attachments-storage volume; only the key is stored here.
CREATE TABLE request_attachment (
    id           UUID PRIMARY KEY,
    request_id   UUID         NOT NULL REFERENCES admin_request (id) ON DELETE CASCADE,
    storage_key  VARCHAR(100) NOT NULL UNIQUE,
    filename     VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes   BIGINT       NOT NULL,
    sha256       VARCHAR(64)  NOT NULL,
    uploaded_by  UUID         NOT NULL,
    uploaded_at  TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_attachment_request ON request_attachment (request_id, uploaded_at);

CREATE TABLE outbox_event (
    id           UUID PRIMARY KEY,
    topic        VARCHAR(200) NOT NULL,
    message_key  VARCHAR(200) NOT NULL,
    event_type   VARCHAR(100) NOT NULL,
    payload      TEXT         NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL,
    published_at TIMESTAMPTZ,
    attempts     INT          NOT NULL DEFAULT 0
);
CREATE INDEX ix_outbox_unpublished ON outbox_event (created_at) WHERE published_at IS NULL;

CREATE TABLE processed_event (
    event_id     UUID PRIMARY KEY,
    event_type   VARCHAR(100) NOT NULL,
    processed_at TIMESTAMPTZ  NOT NULL
);
