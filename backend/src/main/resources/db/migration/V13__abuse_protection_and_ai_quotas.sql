CREATE TABLE login_throttle_buckets (
    bucket_hash CHAR(64) PRIMARY KEY,
    failure_count INTEGER NOT NULL CHECK (failure_count > 0),
    window_started_at TIMESTAMPTZ NOT NULL,
    blocked_until TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX ix_login_throttle_buckets_updated_at ON login_throttle_buckets (updated_at);

CREATE TABLE ai_request_quota_counters (
    scope_type VARCHAR(16) NOT NULL CHECK (scope_type IN ('TENANT', 'USER')),
    scope_id UUID NOT NULL,
    window_start TIMESTAMPTZ NOT NULL,
    request_count INTEGER NOT NULL CHECK (request_count > 0),
    PRIMARY KEY (scope_type, scope_id, window_start)
);

CREATE INDEX ix_ai_request_quota_counters_window_start ON ai_request_quota_counters (window_start);

CREATE TABLE ai_request_concurrency_scopes (
    scope_type VARCHAR(16) NOT NULL CHECK (scope_type IN ('TENANT', 'USER')),
    scope_id UUID NOT NULL,
    PRIMARY KEY (scope_type, scope_id)
);

CREATE TABLE ai_request_leases (
    lease_id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    user_id UUID NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX ix_ai_request_leases_tenant_expiry ON ai_request_leases (tenant_id, expires_at);
CREATE INDEX ix_ai_request_leases_user_expiry ON ai_request_leases (user_id, expires_at);
