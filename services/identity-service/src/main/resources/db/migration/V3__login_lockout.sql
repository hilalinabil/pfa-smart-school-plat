-- ISS-2: temporary lock after repeated failed sign-ins (never permanent, see AuthService.login).
ALTER TABLE credential
    ADD COLUMN failed_attempts INT NOT NULL DEFAULT 0,
    ADD COLUMN locked_until    TIMESTAMPTZ;
