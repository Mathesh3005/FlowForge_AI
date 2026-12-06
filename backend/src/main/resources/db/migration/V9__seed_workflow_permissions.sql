-- Add tenant-scoped permissions for workflow definition and version management.
INSERT INTO permissions (code, description) VALUES
    ('WORKFLOW_READ', 'Read workflow definitions and version history'),
    ('WORKFLOW_CREATE', 'Create workflow definitions'),
    ('WORKFLOW_UPDATE', 'Update workflow metadata and draft versions'),
    ('WORKFLOW_PUBLISH', 'Publish and retire workflow versions')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN (VALUES
    ('TENANT_ADMIN', 'WORKFLOW_READ'),
    ('TENANT_ADMIN', 'WORKFLOW_CREATE'),
    ('TENANT_ADMIN', 'WORKFLOW_UPDATE'),
    ('TENANT_ADMIN', 'WORKFLOW_PUBLISH'),
    ('WORKFLOW_ADMIN', 'WORKFLOW_READ'),
    ('WORKFLOW_ADMIN', 'WORKFLOW_CREATE'),
    ('WORKFLOW_ADMIN', 'WORKFLOW_UPDATE'),
    ('WORKFLOW_ADMIN', 'WORKFLOW_PUBLISH'),
    ('MANAGER', 'WORKFLOW_READ'),
    ('AUDITOR', 'WORKFLOW_READ')
) AS grant_map(role_code, permission_code) ON grant_map.role_code = r.code
JOIN permissions p ON p.code = grant_map.permission_code
WHERE r.tenant_id IS NOT NULL
ON CONFLICT (role_id, permission_id) DO NOTHING;
