# Migration History

Applied migrations V1–V7 were not modified. New V8 seeds permissions and tenant-scoped role grants. The full verification run applied and validated V1–V8 against Testcontainers PostgreSQL 18.7.

| Migration | Schema scope |
|---|---|
| V1 `create_tenants_and_users` | `tenants`, `users`, UUIDs, status/name/email checks and indexes. |
| V2 `create_memberships_and_rbac` | `tenant_memberships`, `roles`, `permissions`, `membership_roles`, `role_permissions`; tenant-scoped foreign keys and role/permission constraints. |
| V3 `create_employee_directory` | `employees`; tenant membership, manager hierarchy and employee-number constraints/indexes. |
| V4 `create_workflow_definitions` | Workflow definitions, versions, steps, and transitions with tenant/version references, statuses, JSONB fields, and route indexes. |
| V5 `create_workflow_runtime` | Workflow instances, step executions, and step attempts, including idempotency and runtime/scheduler constraints. |
| V6 `create_approvals` | Approval tasks and decisions with tenant-safe references, assignment/status constraints, and inbox/history indexes. |
| V7 `create_notifications_and_audit` | Notifications and audit logs with tenant, recipient/actor, resource, correlation, metadata, and read/event indexes. |
| V8 `seed_tenant_rbac_permissions` | Idempotently seeds operation-based permissions and tenant-scoped built-in roles/grants; does not alter V1–V7 tables. |

Schema presence is not equivalent to application support; see `../implementation/IMPLEMENTATION-STATUS.md`.
