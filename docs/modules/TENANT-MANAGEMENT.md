# Tenant Management

**Status: VERIFIED** for the implemented scope; formal security review remains `IN_PROGRESS`.

## Purpose and architecture

Provides authenticated tenant self-provisioning and lifecycle operations. `tenant/controller/TenantController`, request/response DTOs, `Tenant`/`TenantStatus`, `TenantRepository`, and `TenantService` implement the feature. Shared `TenantAccessService`, `TenantAuthorization`, `PageResponse`, and `RbacService` provide membership checks, method security, pagination, and owner role setup.

## Persistence and behavior

Uses `tenants` (V1), `tenant_memberships` (V2), and seeded tenant roles/permissions (V8). Creating a tenant atomically creates the authenticated creator’s active membership, initializes tenant-scoped roles, and assigns `TENANT_ADMIN`. Tenant slug is trimmed/lower-cased and unique; tenant name and slug are DTO validated. An active membership is required to read tenant data; inactive tenant resources are restricted to tenant admins for activation. Membership/role checks are scoped by the caller-supplied tenant path ID and authenticated principal, never by trusting a client owner/user ID.

Create, update, suspend, and activate use transactional service methods; reads are read-only. Suspend accepts only `ACTIVE`; activation accepts only `SUSPENDED`. Administrators can still access suspended tenants to reactivate them. List results include only memberships accessible to the current user and are paginated (default 20, max 100).

## API

- `POST /api/v1/tenants` — create (201).
- `GET /api/v1/tenants?page=&size=` — list accessible tenants.
- `GET /api/v1/tenants/{tenantId}` — get tenant details.
- `PUT /api/v1/tenants/{tenantId}` — update tenant name/slug.
- `POST /api/v1/tenants/{tenantId}/suspend` and `/activate` — lifecycle changes.

All endpoints require an authenticated session and CSRF on unsafe methods. Tenant administration requires the relevant permission or `TENANT_ADMIN`; cross-tenant lookups are scoped and undisclosed resources return 404. Any authenticated user may self-provision; there is no separate platform approval workflow.

## Tests and limitations

`TenantAccessServiceTest` covers tenant membership/status access and passes (2 cases); `TenantMembershipRbacIntegrationTest` covers creation/owner role, update, accessible listing, unauthorized access, and lifecycle validation against PostgreSQL Testcontainers (3 cases shared with Membership/RBAC). Read operations are read-only; create/update/suspend/activate are transactional. Schema uses V1/V2; only new V8 permission/role seed data was added, and V1–V7 were not changed. Registration, recovery, provisioning approval, and formal security review remain outside this milestone.
