ALTER TABLE audit_logs
    ADD COLUMN actor_user_id UUID,
    ADD CONSTRAINT fk_audit_logs_actor_user
        FOREIGN KEY (actor_user_id) REFERENCES users(id) ON DELETE RESTRICT;

CREATE FUNCTION validate_audit_log_user_actor() RETURNS TRIGGER
    LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.actor_type = 'USER' AND (
        NEW.tenant_id IS NULL
        OR NEW.actor_user_id IS NULL
        OR NEW.actor_membership_id IS NULL
        OR NOT EXISTS (
            SELECT 1 FROM tenant_memberships membership
            WHERE membership.tenant_id = NEW.tenant_id
              AND membership.id = NEW.actor_membership_id
              AND membership.user_id = NEW.actor_user_id
        )
    ) THEN
        RAISE EXCEPTION 'user audit actor must match a membership in the event tenant';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_audit_logs_validate_user_actor
    BEFORE INSERT ON audit_logs
    FOR EACH ROW
    EXECUTE FUNCTION validate_audit_log_user_actor();

CREATE FUNCTION reject_audit_log_mutation() RETURNS TRIGGER
    LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'audit_logs is append-only';
END;
$$;

CREATE TRIGGER trg_audit_logs_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON audit_logs
    FOR EACH STATEMENT
    EXECUTE FUNCTION reject_audit_log_mutation();

REVOKE UPDATE, DELETE, TRUNCATE ON audit_logs FROM PUBLIC;

INSERT INTO permissions (code, description)
VALUES ('AUDIT_READ', 'Read tenant audit events')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code = 'AUDIT_READ'
WHERE r.tenant_id IS NOT NULL
  AND r.code IN ('TENANT_ADMIN', 'AUDITOR')
ON CONFLICT DO NOTHING;