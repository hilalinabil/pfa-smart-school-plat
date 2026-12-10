-- Password reset (Phase 7): reset links are one-time tokens like activation links, stored in the
-- same table (hash only) and deleted by the same nightly cleanup. "purpose" keeps them apart: an
-- activation link can never reset a password, and the reverse.
ALTER TABLE activation_token
    ADD COLUMN purpose VARCHAR(20) NOT NULL DEFAULT 'ACTIVATION',
    ADD CONSTRAINT ck_activation_token_purpose CHECK (purpose IN ('ACTIVATION', 'PASSWORD_RESET'));

ALTER TABLE activation_token ALTER COLUMN purpose DROP DEFAULT;

CREATE INDEX ix_activation_token_account_purpose ON activation_token (account_id, purpose, created_at DESC);
