-- =========================================================
-- V7: Notifications and Audit Logs
-- =========================================================


-- =========================================================
-- 1. NOTIFICATIONS
-- =========================================================

CREATE TABLE notifications (
                               id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                               tenant_id UUID NOT NULL,

                               recipient_membership_id UUID NOT NULL,

                               notification_type VARCHAR(80) NOT NULL,

                               title VARCHAR(180) NOT NULL,

                               message TEXT NOT NULL,

                               resource_type VARCHAR(80),

                               resource_id UUID,

                               read_at TIMESTAMPTZ,

                               created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                               CONSTRAINT fk_notifications_tenant
                                   FOREIGN KEY (tenant_id)
                                       REFERENCES tenants(id)
                                       ON DELETE RESTRICT,

                               CONSTRAINT fk_notifications_recipient
                                   FOREIGN KEY (tenant_id, recipient_membership_id)
                                       REFERENCES tenant_memberships(tenant_id, id)
                                       ON DELETE RESTRICT,

                               CONSTRAINT chk_notifications_type
                                   CHECK (length(trim(notification_type)) > 0),

                               CONSTRAINT chk_notifications_title
                                   CHECK (length(trim(title)) > 0),

                               CONSTRAINT chk_notifications_message
                                   CHECK (length(trim(message)) > 0),

                               CONSTRAINT chk_notifications_resource_type
                                   CHECK (
                                       resource_type IS NULL
                                           OR length(trim(resource_type)) > 0
                                       )
);


-- =========================================================
-- 2. NOTIFICATION INDEXES
-- =========================================================

-- User notification feed
CREATE INDEX idx_notifications_recipient_created
    ON notifications (
                      tenant_id,
                      recipient_membership_id,
                      created_at DESC
        );

-- Unread notifications
CREATE INDEX idx_notifications_unread
    ON notifications (
                      tenant_id,
                      recipient_membership_id,
                      created_at DESC
        )
    WHERE read_at IS NULL;


-- =========================================================
-- 3. AUDIT LOGS
-- =========================================================

CREATE TABLE audit_logs (
                            id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                            tenant_id UUID,

                            actor_membership_id UUID,

                            actor_type VARCHAR(20) NOT NULL,

                            action VARCHAR(120) NOT NULL,

                            resource_type VARCHAR(80) NOT NULL,

                            resource_id UUID,

                            correlation_id UUID,

                            ip_address INET,

                            metadata JSONB NOT NULL DEFAULT '{}'::jsonb,

                            occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                            CONSTRAINT fk_audit_logs_tenant
                                FOREIGN KEY (tenant_id)
                                    REFERENCES tenants(id)
                                    ON DELETE RESTRICT,

                            CONSTRAINT fk_audit_logs_actor
                                FOREIGN KEY (tenant_id, actor_membership_id)
                                    REFERENCES tenant_memberships(tenant_id, id)
                                    ON DELETE RESTRICT,

                            CONSTRAINT chk_audit_logs_actor_type
                                CHECK (
                                    actor_type IN ('USER', 'SYSTEM', 'AI_AGENT')
                                    ),

                            CONSTRAINT chk_audit_logs_action
                                CHECK (length(trim(action)) > 0),

                            CONSTRAINT chk_audit_logs_resource_type
                                CHECK (length(trim(resource_type)) > 0),

                            CONSTRAINT chk_audit_logs_metadata
                                CHECK (jsonb_typeof(metadata) = 'object'),

                            CONSTRAINT chk_audit_logs_platform_actor
                                CHECK (
                                    tenant_id IS NOT NULL
                                        OR actor_membership_id IS NULL
                                    )
);


-- =========================================================
-- 4. AUDIT LOG INDEXES
-- =========================================================

-- Tenant audit history
CREATE INDEX idx_audit_logs_tenant_occurred
    ON audit_logs (
                   tenant_id,
                   occurred_at DESC
        )
    WHERE tenant_id IS NOT NULL;

-- Resource-specific audit history
CREATE INDEX idx_audit_logs_resource
    ON audit_logs (
                   tenant_id,
                   resource_type,
                   resource_id,
                   occurred_at DESC
        )
    WHERE tenant_id IS NOT NULL;

-- Correlation-based tracing
CREATE INDEX idx_audit_logs_correlation
    ON audit_logs (correlation_id)
    WHERE correlation_id IS NOT NULL;