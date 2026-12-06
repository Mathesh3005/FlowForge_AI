ALTER TABLE workflow_instances
    ADD COLUMN context_data JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD CONSTRAINT chk_workflow_instances_context_object
        CHECK (jsonb_typeof(context_data) = 'object');

ALTER TABLE step_executions
    ADD COLUMN lease_token UUID;

CREATE UNIQUE INDEX uq_step_executions_lease_token
    ON step_executions (lease_token)
    WHERE lease_token IS NOT NULL;

INSERT INTO permissions (code, description) VALUES
    ('WORKFLOW_EXECUTE', 'Start published workflow instances'),
    ('WORKFLOW_RUN_READ', 'Read workflow execution history'),
    ('WORKFLOW_RUN_CANCEL', 'Cancel active workflow instances'),
    ('APPROVAL_TASK_READ', 'Read assigned approval tasks'),
    ('APPROVAL_DECIDE', 'Approve or reject assigned approval tasks')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN (VALUES
    ('TENANT_ADMIN', 'WORKFLOW_EXECUTE'),
    ('TENANT_ADMIN', 'WORKFLOW_RUN_READ'),
    ('TENANT_ADMIN', 'WORKFLOW_RUN_CANCEL'),
    ('TENANT_ADMIN', 'APPROVAL_TASK_READ'),
    ('TENANT_ADMIN', 'APPROVAL_DECIDE'),
    ('WORKFLOW_ADMIN', 'WORKFLOW_EXECUTE'),
    ('WORKFLOW_ADMIN', 'WORKFLOW_RUN_READ'),
    ('WORKFLOW_ADMIN', 'WORKFLOW_RUN_CANCEL'),
    ('MANAGER', 'WORKFLOW_RUN_READ'),
    ('MANAGER', 'APPROVAL_TASK_READ'),
    ('MANAGER', 'APPROVAL_DECIDE'),
    ('AUDITOR', 'WORKFLOW_RUN_READ'),
    ('AUDITOR', 'APPROVAL_TASK_READ')
) AS grant_map(role_code, permission_code) ON grant_map.role_code = r.code
JOIN permissions p ON p.code = grant_map.permission_code
WHERE r.tenant_id IS NOT NULL
ON CONFLICT (role_id, permission_id) DO NOTHING;
