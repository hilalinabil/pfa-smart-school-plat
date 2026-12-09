-- AI bounded context schema (ai_db), shared by the AI Service and the Ingestion Worker
-- (README §5). The pgvector extension is created by infrastructure/postgres/init (superuser);
-- IF NOT EXISTS keeps this file runnable on a database where it already exists.
CREATE EXTENSION IF NOT EXISTS vector;

-- ---------------------------------------------------------------- indexed documents

-- One row per document that currently has chunks: the indexed version and the data needed for
-- citations. Copied from document.events; document-service stays the owner of documents.
CREATE TABLE indexed_document (
    document_id     UUID PRIMARY KEY,
    version_number  INT           NOT NULL,
    title           VARCHAR(300)  NOT NULL,
    filename        VARCHAR(255)  NOT NULL,
    category_code   VARCHAR(100)  NOT NULL,
    visibility      VARCHAR(20)   NOT NULL,
    department_code VARCHAR(100),
    sha256          VARCHAR(64)   NOT NULL,
    chunk_count     INT           NOT NULL,
    embedding_model VARCHAR(200)  NOT NULL,   -- model that produced this document's vectors
    indexed_at      TIMESTAMPTZ   NOT NULL,
    updated_at      TIMESTAMPTZ   NOT NULL,
    CONSTRAINT ck_indexed_document_visibility CHECK (visibility IN ('PUBLIC', 'RESTRICTED')),
    CONSTRAINT ck_indexed_document_version CHECK (version_number >= 1)
);

-- ---------------------------------------------------------------- chunks and vectors

-- visibility + department_code are copied on every chunk so that the access filter is part of
-- the retrieval query itself (README §7.2 step 6), next to the vector search. They are updated
-- in place when document-service publishes DocumentAccessChanged.
CREATE TABLE document_chunk (
    id              UUID PRIMARY KEY,
    document_id     UUID          NOT NULL REFERENCES indexed_document (document_id) ON DELETE CASCADE,
    version_number  INT           NOT NULL,
    chunk_index     INT           NOT NULL,      -- order inside the document, from 0
    content         TEXT          NOT NULL,
    page_number     INT,                         -- 1-based, PDF only
    visibility      VARCHAR(20)   NOT NULL,
    department_code VARCHAR(100),
    -- Size from EMBEDDING_DIMENSIONS at first start; see embedding_config below.
    embedding       vector(${embedding_dimensions}) NOT NULL,
    CONSTRAINT uk_document_chunk UNIQUE (document_id, chunk_index),
    CONSTRAINT ck_document_chunk_visibility CHECK (visibility IN ('PUBLIC', 'RESTRICTED'))
);
-- Approximate nearest-neighbour search on cosine distance (the retrieval query orders by <=>).
CREATE INDEX ix_document_chunk_embedding ON document_chunk USING hnsw (embedding vector_cosine_ops);
CREATE INDEX ix_document_chunk_access ON document_chunk (visibility, department_code);

-- ---------------------------------------------------------------- embedding model in use

-- Exactly one row: the model whose vectors are stored. Vectors of different models are not
-- comparable, so the services refuse to start with another model while chunks exist
-- (app/db/embedding_config.py). With no chunks, the row and the column size simply follow the
-- configuration.
CREATE TABLE embedding_config (
    id         BOOLEAN      PRIMARY KEY DEFAULT TRUE CHECK (id),
    provider   VARCHAR(100) NOT NULL,
    model      VARCHAR(200) NOT NULL,
    dimensions INT          NOT NULL CHECK (dimensions BETWEEN 1 AND 2000),
    updated_at TIMESTAMPTZ  NOT NULL
);

-- ---------------------------------------------------------------- events (README §5)

-- Results for document.processing.results, written in the same transaction as the chunks and
-- published afterwards (transactional outbox).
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

-- Idempotent consumer: eventIds of document.events already handled.
CREATE TABLE processed_event (
    event_id     UUID PRIMARY KEY,
    event_type   VARCHAR(100) NOT NULL,
    processed_at TIMESTAMPTZ  NOT NULL
);
