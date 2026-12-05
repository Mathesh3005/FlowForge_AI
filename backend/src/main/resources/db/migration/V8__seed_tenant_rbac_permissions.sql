-- Seed the permission vocabulary used by the implemented tenant and employee APIs.
INSERT INTO permissions (code, description) VALUES
    ('TENANT_READ', 'Read tenant details and accessible tenant listings'),
    ('TENANT_UPDATE', 'Update tenant details and lifecycle status'),
    ('MEMBERSHIP_READ', 'Read tenant memberships'),
    ('MEMBERSHIP_MANAGE', 'Invite, suspend, activate, and remove tenant memberships'),
    ('ROLE_READ', 'Read tenant roles and the permission catalog'),
    ('ROLE_MANAGE', 'Create tenant roles and assign roles and permissions'),
    ('EMPLOYEE_READ', 'List and read employee profiles'),
    ('EMPLOYEE_CREATE', 'Create employee profiles'),
    ('EMPLOYEE_UPDATE', 'Update employee profiles'),
    ('EMPLOYEE_STATUS_MANAGE', 'Activate and deactivate employee profiles')
ON CONFLICT (code) DO NOTHING;

-- Give tenants that predate this migration the same tenant-scoped role catalog.
INSERT INTO roles (tenant_id, code, name)
SELECT t.id, role.code, role.name
FROM tenants t
CROSS JOIN (VALUES
    ('TENANT_ADMIN', 'Tenant Administrator'),
    ('WORKFLOW_ADMIN', 'Workflow Administrator'),
    ('MANAGER', 'Manager'),
    ('EMPLOYEE', 'Employee'),
    ('AUDITOR', 'Auditor')
) AS role(code, name)
ON CONFLICT (tenant_id, code) WHERE tenant_id IS NOT NULL DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN (VALUES
    ('TENANT_ADMIN', 'TENANT_READ'),
    ('TENANT_ADMIN', 'TENANT_UPDATE'),
    ('TENANT_ADMIN', 'MEMBERSHIP_READ'),
    ('TENANT_ADMIN', 'MEMBERSHIP_MANAGE'),
    ('TENANT_ADMIN', 'ROLE_READ'),
    ('TENANT_ADMIN', 'ROLE_MANAGE'),
    ('TENANT_ADMIN', 'EMPLOYEE_READ'),
    ('TENANT_ADMIN', 'EMPLOYEE_CREATE'),
    ('TENANT_ADMIN', 'EMPLOYEE_UPDATE'),
    ('TENANT_ADMIN', 'EMPLOYEE_STATUS_MANAGE'),
    ('WORKFLOW_ADMIN', 'TENANT_READ'),
    ('MANAGER', 'TENANT_READ'),
    ('MANAGER', 'EMPLOYEE_READ'),
    ('MANAGER', 'EMPLOYEE_UPDATE'),
    ('EMPLOYEE', 'TENANT_READ'),
    ('AUDITOR', 'TENANT_READ'),
    ('AUDITOR', 'MEMBERSHIP_READ'),
    ('AUDITOR', 'ROLE_READ'),
    ('AUDITOR', 'EMPLOYEE_READ')
) AS grant_map(role_code, permission_code) ON grant_map.role_code = r.code
JOIN permissions p ON p.code = grant_map.permission_code
WHERE r.tenant_id IS NOT NULL
ON CONFLICT (role_id, permission_id) DO NOTHING;
