# Role-Based Access Control

**Status: VERIFIED** for tenant-scoped APIs and permissions; formal security review remains `IN_PROGRESS`.

## Architecture and persistence

`rbac/controller/RbacController`, DTOs, `Role`, `Permission`, `MembershipRole`, `RolePermission`, their repositories, and `RbacService` implement the module. `common/security/TenantAuthorization` backs Spring method-level authorization; `TenantAccessService` requires an active membership before permission checks. Tables are `roles`, `permissions`, `membership_roles`, and `role_permissions` from V2, with seeded permission/role grants from V8.

## Built-in roles and permissions

The tenant roles are `TENANT_ADMIN`, `WORKFLOW_ADMIN`, `MANAGER`, `EMPLOYEE`, and `AUDITOR`. Permission catalog: `TENANT_READ`, `TENANT_UPDATE`, `MEMBERSHIP_READ`, `MEMBERSHIP_MANAGE`, `ROLE_READ`, `ROLE_MANAGE`, `EMPLOYEE_READ`, `EMPLOYEE_CREATE`, `EMPLOYEE_UPDATE`, and `EMPLOYEE_STATUS_MANAGE`. Grants are based on implemented tenant, membership, role, and employee operations; workflow permissions are deferred. V8 seeds new permission rows idempotently and gives tenant roles the operation-appropriate grants.

Custom roles and permission replacements are limited to permissions the actor currently holds. Role assignments require `ROLE_MANAGE`, an active actor membership, and a role belonging to the requested tenant; `TENANT_ADMIN` assignment is restricted to tenant admins. The final active tenant-admin role cannot be removed. Permission evaluation joins the membership’s tenant-scoped role assignments and is denied for inactive memberships. Unsafe requests require CSRF; APIs also use method-level authorization and service checks.

## API and transaction boundaries

- `GET /api/v1/tenants/{tenantId}/roles` and `/permissions` — list tenant roles or permission catalog (`ROLE_READ`).
- `POST /api/v1/tenants/{tenantId}/roles` — create a role with validated permission codes (`ROLE_MANAGE`).
- `PUT /api/v1/tenants/{tenantId}/roles/{roleId}/permissions` — replace its permission set.
- `POST /api/v1/tenants/{tenantId}/memberships/{membershipId}/roles` — assign a tenant role.
- `DELETE /api/v1/tenants/{tenantId}/memberships/{membershipId}/roles/{roleId}` — remove an assignment (204).

Writes are transactional; permission/role reads are read-only. DTOs are used at API boundaries.

## Tests and limitations

`RbacServiceTest` passes (2 unit cases); `TenantMembershipRbacIntegrationTest` covers permission validation, role delegation, assignment/removal, authorization, tenant isolation, and privilege-escalation prevention against PostgreSQL Testcontainers (3 integration cases shared with Tenant/Membership). Writes are transactional; permission/role reads are read-only. Although V2 permits `roles.tenant_id IS NULL`, its composite `membership_roles(tenant_id, role_id)` foreign key requires a matching tenant-scoped role. The API therefore deliberately does not assign global roles to tenant memberships; global user identities can hold memberships in multiple tenants. Changing that model would require a separately designed migration, not bypassing the existing constraint.
