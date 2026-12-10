CREATE TABLE email_verification_resend_buckets (
    bucket_hash CHAR(64) PRIMARY KEY,
    scope_type VARCHAR(16) NOT NULL CHECK (scope_type IN ('ACCOUNT', 'SOURCE')),
    request_count INTEGER NOT NULL CHECK (request_count > 0),
    window_started_at TIMESTAMPTZ NOT NULL,
    next_allowed_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX ix_email_verification_resend_buckets_updated_at
    ON email_verification_resend_buckets (updated_at);
