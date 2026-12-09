-- Assistant Service schema (assistant_db). Owned by this service only (README §5).
-- A conversation belongs to exactly one user; nobody else can read it (not even administrators).

CREATE TABLE conversation (
    id              UUID PRIMARY KEY,
    owner_id        UUID          NOT NULL,     -- user ID (token "sub"); no foreign key across services
    title           VARCHAR(200)  NOT NULL,
    auto_title      BOOLEAN       NOT NULL,     -- true until renamed: the first question becomes the title
    message_count   INT           NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ   NOT NULL,
    updated_at      TIMESTAMPTZ   NOT NULL,     -- last question, answer or rename (retention uses it)
    version         BIGINT        NOT NULL DEFAULT 0,   -- optimistic locking (parallel questions)
    CONSTRAINT ck_conversation_count CHECK (message_count >= 0)
);
CREATE INDEX ix_conversation_owner ON conversation (owner_id, updated_at DESC);
CREATE INDEX ix_conversation_updated ON conversation (updated_at);

-- One row per message; a question and its answer are always stored together.
CREATE TABLE chat_message (
    id              UUID PRIMARY KEY,
    conversation_id UUID          NOT NULL REFERENCES conversation (id) ON DELETE CASCADE,
    seq             INT           NOT NULL,     -- order inside the conversation, from 1
    role            VARCHAR(20)   NOT NULL,
    content         TEXT          NOT NULL,
    answer_status   VARCHAR(20),               -- assistant messages: ANSWERED or NO_CONTEXT
    model           VARCHAR(200),              -- assistant messages: chat model that wrote it
    latency_ms      INT,                       -- assistant messages: time to get the answer
    created_at      TIMESTAMPTZ   NOT NULL,
    CONSTRAINT uk_chat_message_seq UNIQUE (conversation_id, seq),
    CONSTRAINT ck_chat_message_role CHECK (role IN ('USER', 'ASSISTANT')),
    CONSTRAINT ck_chat_message_status CHECK (
        (role = 'USER' AND answer_status IS NULL)
        OR (role = 'ASSISTANT' AND answer_status IN ('ANSWERED', 'NO_CONTEXT')))
);

-- Sources cited by an assistant message (README §5: "cited sources"). Copied from the AI Service
-- answer, so the conversation keeps its references even if the document changes later.
CREATE TABLE message_citation (
    id              UUID PRIMARY KEY,
    message_id      UUID          NOT NULL REFERENCES chat_message (id) ON DELETE CASCADE,
    citation_index  INT           NOT NULL,     -- the [n] used in the answer
    chunk_id        UUID          NOT NULL,
    document_id     UUID          NOT NULL,
    version_number  INT           NOT NULL,
    title           VARCHAR(300)  NOT NULL,
    filename        VARCHAR(255)  NOT NULL,
    page_number     INT,
    excerpt         TEXT          NOT NULL,
    score           DOUBLE PRECISION NOT NULL
);
CREATE INDEX ix_message_citation_message ON message_citation (message_id);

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
