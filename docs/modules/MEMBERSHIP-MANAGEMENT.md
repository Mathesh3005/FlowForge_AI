# Membership Management

**Status: VERIFIED** for registered-user invitations, acceptance, status, and removal flows; formal security review remains `IN_PROGRESS`.

## Architecture and persistence

Implemented by `membership/controller/MembershipController`, invite/status/response DTOs, `TenantMembership`/`MembershipStatus`, `MembershipRepository`, and transactional `MembershipService`. Uses `tenant_memberships` (V2), `users` (V1), tenant roles and role assignments (`roles`, `membership_roles`, `role_permissions` from V2). `RbacService` assigns the default tenant `EMPLOYEE` role to invited memberships; `IdentityController` uses membership summaries in `/auth/me`.

## Business rules and security

One global user can have memberships in multiple tenants; the V2 `(tenant_id, user_id)` unique constraint prevents duplicates within one tenant. Invitation requires an active `MEMBERSHIP_MANAGE` actor and an existing active user account, creates an `INVITED` membership, and assigns the default employee role. Acceptance is allowed only to the invited authenticated user and only while the tenant is active. Suspended/removed memberships do not authorize tenant access or contribute active-member permissions. Status transitions are validated; invited memberships cannot be activated by an administrator's status patch, removed memberships cannot be revived, and the final active `TENANT_ADMIN` cannot be suspended/removed. Removal changes status to `REMOVED` rather than deleting the membership or historical business records.

Tenant ID and membership IDs are always resolved together; inaccessible membership records are returned as not found to avoid cross-tenant/user enumeration. Reads/writes use transactional service methods; list/current-user queries are read-only. Lists are paginated (default 20, max 100). Request DTOs validate email/status.

## API

- `POST /api/v1/tenants/{tenantId}/memberships/invitations` — invite registered active user (201).
- `GET /api/v1/tenants/{tenantId}/memberships?page=&size=` — list (requires `MEMBERSHIP_READ`).
- `GET /api/v1/tenants/{tenantId}/memberships/{membershipId}` — self details or authorized tenant-member details.
- `POST /api/v1/tenants/{tenantId}/memberships/{membershipId}/accept` — accept own invitation.
- `PATCH /api/v1/tenants/{tenantId}/memberships/{membershipId}/status` — validated status update (requires `MEMBERSHIP_MANAGE`).
- `DELETE /api/v1/tenants/{tenantId}/memberships/{membershipId}` — soft-remove (204, requires `MEMBERSHIP_MANAGE`).

Unsafe methods require authenticated session and CSRF. Authorization is enforced in controller method security and the service layer.

## Tests and limitations

`MembershipServiceTest` passes (1 unit case); `TenantMembershipRbacIntegrationTest` uses PostgreSQL Testcontainers for duplicate invitation, acceptance by the intended user, cross-tenant access, suspension rejection, role/default membership behavior, and historical soft removal (3 integration cases shared with Tenant/RBAC). Writes are transactional; list/current-user queries are read-only. V2 constraints are preserved and V8 adds only seed data. Invitations are in-app only: unregistered users cannot yet be invited and no email/notification delivery is implemented. Membership deactivation does not delete employee or other historical business records.
