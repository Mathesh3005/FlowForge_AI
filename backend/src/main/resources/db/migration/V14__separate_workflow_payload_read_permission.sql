INSERT INTO permissions (code, description) VALUES
    ('WORKFLOW_RUN_PAYLOAD_READ', 'Read workflow execution input, context, and output payloads')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code = 'WORKFLOW_RUN_PAYLOAD_READ'
WHERE r.tenant_id IS NOT NULL AND r.code = 'TENANT_ADMIN'
ON CONFLICT (role_id, permission_id) DO NOTHING;
