-- Document Service schema (document_db). Owned by this service only (README §5).
-- Files are not stored here: only their metadata and storage key. The content lives in the
-- document-storage volume, behind the DocumentStorage interface (README §5 "File storage").

-- ---------------------------------------------------------------- categories (reference data)

CREATE TABLE category (
    code        VARCHAR(100)  PRIMARY KEY,
    name        VARCHAR(200)  NOT NULL,
    description VARCHAR(1000),
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by  UUID,                          -- null for the categories seeded by migrations
    CONSTRAINT ck_category_code CHECK (code ~ '^[a-z0-9][a-z0-9_-]{0,99}$')
);
CREATE UNIQUE INDEX uk_category_name ON category (lower(name));

-- ---------------------------------------------------------------- documents

-- visibility + department_code are the access rules (README §8.1): PUBLIC needs
-- document:read:public, RESTRICTED needs document:read:restricted and, when a department is
-- set, that department in the token scopes. Never role names.
CREATE TABLE document (
    id              UUID PRIMARY KEY,
    title           VARCHAR(300)  NOT NULL,
    description     VARCHAR(4000),
    category_code   VARCHAR(100)  NOT NULL REFERENCES category (code),
    visibility      VARCHAR(20)   NOT NULL,
    -- Department code owned by user-service (no foreign key across services).
    department_code VARCHAR(100),
    status          VARCHAR(20)   NOT NULL,     -- ACTIVE, or DELETED (logical deletion)
    indexing_status VARCHAR(20)   NOT NULL,     -- set from document.processing.results
    indexing_error  VARCHAR(1000),
    current_version INT           NOT NULL,
    created_at      TIMESTAMPTZ   NOT NULL,
    created_by      UUID          NOT NULL,
    updated_at      TIMESTAMPTZ   NOT NULL,
    updated_by      UUID          NOT NULL,
    deleted_at      TIMESTAMPTZ,
    deleted_by      UUID,
    version         BIGINT        NOT NULL DEFAULT 0,   -- optimistic locking
    CONSTRAINT ck_document_visibility CHECK (visibility IN ('PUBLIC', 'RESTRICTED')),
    CONSTRAINT ck_document_status CHECK (status IN ('ACTIVE', 'DELETED')),
    CONSTRAINT ck_document_indexing_status CHECK (indexing_status IN ('PENDING', 'INDEXED', 'FAILED')),
    CONSTRAINT ck_document_department CHECK (department_code IS NULL OR department_code ~ '^[a-z0-9][a-z0-9_-]{0,99}$'),
    CONSTRAINT ck_document_deleted CHECK ((status = 'DELETED') = (deleted_at IS NOT NULL))
);
CREATE INDEX ix_document_category ON document (category_code) WHERE status = 'ACTIVE';
CREATE INDEX ix_document_access ON document (visibility, department_code) WHERE status = 'ACTIVE';
CREATE INDEX ix_document_updated ON document (updated_at DESC) WHERE status = 'ACTIVE';

-- Every uploaded file is a version; a new upload never overwrites an older one.
CREATE TABLE document_version (
    id                UUID PRIMARY KEY,
    document_id       UUID          NOT NULL REFERENCES document (id),
    version_number    INT           NOT NULL,
    original_filename VARCHAR(255)  NOT NULL,   -- shown to users only; never used as a path
    content_type      VARCHAR(100)  NOT NULL,   -- detected from the content, not the client
    size_bytes        BIGINT        NOT NULL,
    sha256            VARCHAR(64)   NOT NULL,
    storage_key       VARCHAR(300)  NOT NULL UNIQUE,
    uploaded_at       TIMESTAMPTZ   NOT NULL,
    uploaded_by       UUID          NOT NULL,
    CONSTRAINT uk_document_version UNIQUE (document_id, version_number),
    CONSTRAINT ck_document_version_size CHECK (size_bytes > 0)
);

-- ---------------------------------------------------------------- events (README §5)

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
