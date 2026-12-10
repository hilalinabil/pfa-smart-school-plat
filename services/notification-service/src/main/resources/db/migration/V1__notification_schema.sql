-- Notification Service schema (notification_db). Owned by this service only (README §5).

-- In-app notifications: one row per recipient. Only the recipient can read it.
CREATE TABLE notification (
    id              UUID PRIMARY KEY,
    recipient_id    UUID          NOT NULL,     -- user ID; no foreign key across services
    category        VARCHAR(40)   NOT NULL,
    title           VARCHAR(200)  NOT NULL,
    body            TEXT          NOT NULL,
    link            VARCHAR(500),               -- path in the web application, e.g. /documents/{id}
    source_event_id UUID          NOT NULL,     -- the event that caused it
    created_at      TIMESTAMPTZ   NOT NULL,
    read_at         TIMESTAMPTZ,
    CONSTRAINT uk_notification_source UNIQUE (source_event_id, recipient_id)
);
CREATE INDEX ix_notification_recipient ON notification (recipient_id, created_at DESC);
CREATE INDEX ix_notification_unread ON notification (recipient_id) WHERE read_at IS NULL;

-- A user can switch off a category of in-app notifications. No row = enabled.
-- Account emails (activation, password reset) are not optional and not listed here.
CREATE TABLE notification_preference (
    user_id     UUID        NOT NULL,
    category    VARCHAR(40) NOT NULL,
    enabled     BOOLEAN     NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, category)
);

-- Delivery record of every email. Never stores the parameters or the body: account emails carry
-- one-time secrets (contracts/events/notification.commands.md).
CREATE TABLE email_delivery (
    id              UUID PRIMARY KEY,
    source_event_id UUID          NOT NULL UNIQUE,
    recipient_id    UUID          NOT NULL,
    recipient_email VARCHAR(254)  NOT NULL,
    template        VARCHAR(100)  NOT NULL,
    status          VARCHAR(20)   NOT NULL,
    sent_at         TIMESTAMPTZ   NOT NULL,
    CONSTRAINT ck_email_delivery_status CHECK (status IN ('SENT'))
);
CREATE INDEX ix_email_delivery_recipient ON email_delivery (recipient_id, sent_at DESC);

-- Who asked for the indexing of a document version (from DocumentProcessingRequested), so the
-- result (document.processing.results carries no user) can be notified to that person.
CREATE TABLE indexing_request (
    document_id     UUID         NOT NULL,
    version_number  INT          NOT NULL,
    requested_by    UUID         NOT NULL,
    title           VARCHAR(300) NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (document_id, version_number)
);

-- Idempotent consumers: events already handled.
CREATE TABLE processed_event (
    event_id     UUID PRIMARY KEY,
    event_type   VARCHAR(100) NOT NULL,
    processed_at TIMESTAMPTZ  NOT NULL
);
