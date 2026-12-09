ALTER TABLE users DROP CONSTRAINT chk_users_status;

ALTER TABLE users ADD CONSTRAINT chk_users_status
    CHECK (status IN ('PENDING_VERIFICATION', 'ACTIVE', 'LOCKED', 'DISABLED'));

CREATE TABLE email_verification_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_email_verification_token_hash UNIQUE (token_hash),
    CONSTRAINT chk_email_verification_token_expiry CHECK (expires_at > created_at)
);

CREATE UNIQUE INDEX uq_email_verification_one_pending_per_user
    ON email_verification_tokens(user_id)
    WHERE consumed_at IS NULL;

CREATE INDEX idx_email_verification_token_user
    ON email_verification_tokens(user_id);
