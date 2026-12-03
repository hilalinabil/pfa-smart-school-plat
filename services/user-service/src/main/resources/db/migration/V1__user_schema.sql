-- User Profile Service schema (user_db). Owned by this service only (README §5).
-- No credentials here: they belong to the Identity & Access Service.

-- ---------------------------------------------------------------- organisation (reference data)

CREATE TABLE department (
    code       VARCHAR(100) PRIMARY KEY,     -- also used as role-assignment scope value (README §8.1)
    name       VARCHAR(200) NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_department_code CHECK (code ~ '^[a-z0-9][a-z0-9_-]{0,99}$')
);

CREATE TABLE programme (
    code            VARCHAR(100) PRIMARY KEY,
    name            VARCHAR(200) NOT NULL,
    department_code VARCHAR(100) NOT NULL REFERENCES department (code),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_programme_code CHECK (code ~ '^[a-z0-9][a-z0-9_-]{0,99}$')
);
CREATE INDEX ix_programme_department ON programme (department_code);

-- ---------------------------------------------------------------- profiles

CREATE TABLE user_profile (
    id              UUID PRIMARY KEY,         -- the user ID, generated here and shared with identity-service
    email           VARCHAR(254) NOT NULL,    -- institutional email = sign-in identifier; immutable
    first_name      VARCHAR(100) NOT NULL,
    last_name       VARCHAR(100) NOT NULL,
    user_type       VARCHAR(20)  NOT NULL,
    department_code VARCHAR(100) REFERENCES department (code),
    programme_code  VARCHAR(100) REFERENCES programme (code),
    staff_unit      VARCHAR(200),
    student_number  VARCHAR(50),
    phone           VARCHAR(30),
    -- Local copy of the account status, updated from identity.events (README §5 "Local data copies").
    account_status  VARCHAR(30)  NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    created_by      UUID,
    updated_at      TIMESTAMPTZ  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_user_type CHECK (user_type IN ('STUDENT', 'TEACHER', 'STAFF')),
    CONSTRAINT ck_account_status CHECK (account_status IN ('PENDING_ACTIVATION', 'ACTIVE', 'DEACTIVATED')),
    CONSTRAINT ck_student_programme CHECK (user_type <> 'STUDENT' OR programme_code IS NOT NULL)
);
CREATE UNIQUE INDEX uk_user_profile_email ON user_profile (lower(email));
CREATE UNIQUE INDEX uk_user_profile_student_number ON user_profile (student_number) WHERE student_number IS NOT NULL;
CREATE INDEX ix_user_profile_department ON user_profile (department_code);
CREATE INDEX ix_user_profile_name ON user_profile (lower(last_name), lower(first_name));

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
