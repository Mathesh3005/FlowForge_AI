# Migration History

Applied migrations V1–V10 were not modified. V11 extends the `step_attempts.status` check constraint to permit `CANCELLED`, matching the entity status used when an active workflow is cancelled. The 2026-12-06 `clean verify` run passed with Testcontainers PostgreSQL and Flyway applied/validated V1–V11; see `../testing/TEST-RESULTS.md` for exact test results.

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
| V9 `seed_workflow_permissions` | Seeds workflow definition read/create/update/publish permissions. |
| V10 `workflow_runtime_foundation` | Adds object-shaped `workflow_instances.context_data`, nullable unique `step_executions.lease_token` fencing, and `WORKFLOW_EXECUTE`, `WORKFLOW_RUN_READ`, `WORKFLOW_RUN_CANCEL`, `APPROVAL_TASK_READ`, and `APPROVAL_DECIDE` with built-in role grants. |
| V11 `cancelled_step_attempts` | Extends the `step_attempts.status` check constraint with `CANCELLED`; V1–V10 remain unchanged. |

Schema presence is not equivalent to application support; see `../implementation/IMPLEMENTATION-STATUS.md`.
