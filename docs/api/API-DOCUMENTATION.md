# Implemented API Documentation

This document describes only endpoints present in the backend. The existing `FlowForge_AI_API_Contract_v1.0.md` is preserved as a design artifact; planned contract endpoints are not evidence of implementation.

JSON requests use `Content-Type: application/json`. All unsafe methods require CSRF; obtain a token from `GET /api/v1/auth/csrf` and send it using the returned header name. All tenant APIs require the authenticated session and take tenant IDs in the route; every service/repository operation scopes reads and authorization by that tenant.

| Method and path | Access | Behavior |
|---|---|---|
| `GET /api/v1/auth/csrf` | Public | Returns `headerName` and a CSRF `token`. |
| `POST /api/v1/auth/register` | Public + CSRF | Requires registration enabled; accepts `displayName`, `email`, `password`; returns 201 with `userId`, normalized `email`, `status`. |
| `POST /api/v1/auth/login` | Public + CSRF | Accepts `email`, `password`; returns 200 current-user DTO and persists session authentication. Invalid credentials return generic 401. |
| `POST /api/v1/auth/logout` | Authenticated + CSRF | Invalidates the current security context/session; returns 204. |
| `GET /api/v1/auth/me` | Authenticated | Returns `id`, `displayName`, `email`, and membership summaries with tenant, status, role codes, and active-membership permission codes. |

Registration validates nonblank name/email/password, email shape and maximum length 320, display name maximum 160, and password minimum 12 characters. Service validation also caps BCrypt input at 72 UTF-8 bytes. Registration is disabled by default; configure `FLOWFORGE_REGISTRATION_ENABLED=true` to opt in.

## Tenant and Membership APIs

| Method and path | Behavior / authorization |
|---|---|
| `POST /api/v1/tenants` | Creates tenant and owner `TENANT_ADMIN` membership; returns 201. Any authenticated user can self-provision. |
| `GET /api/v1/tenants?page=0&size=20` | Paginated accessible tenants. |
| `GET /api/v1/tenants/{tenantId}` | Reads a tenant after active membership check. |
| `PUT /api/v1/tenants/{tenantId}` | Updates tenant name/slug; requires `TENANT_UPDATE`. |
| `POST /api/v1/tenants/{tenantId}/suspend` | Suspends an active tenant; requires `TENANT_UPDATE`. |
| `POST /api/v1/tenants/{tenantId}/activate` | Activates a suspended tenant; requires `TENANT_ADMIN`. |
| `POST /api/v1/tenants/{tenantId}/memberships/invitations` | Creates an invited membership for an existing active global user; requires `MEMBERSHIP_MANAGE`; returns 201. |
| `GET /api/v1/tenants/{tenantId}/memberships?page=0&size=20` | Paginated member list; requires `MEMBERSHIP_READ`. |
| `GET /api/v1/tenants/{tenantId}/memberships/{membershipId}` | Reads own membership or, with permission, another member. |
| `POST /api/v1/tenants/{tenantId}/memberships/{membershipId}/accept` | Invited user accepts their own invitation. |
| `PATCH /api/v1/tenants/{tenantId}/memberships/{membershipId}/status` | Changes allowed membership status; requires `MEMBERSHIP_MANAGE`. |
| `DELETE /api/v1/tenants/{tenantId}/memberships/{membershipId}` | Soft-removes membership; requires `MEMBERSHIP_MANAGE`; returns 204. |

## RBAC APIs

| Method and path | Behavior / authorization |
|---|---|
| `GET /api/v1/tenants/{tenantId}/roles` | Lists tenant roles; requires `ROLE_READ`. |
| `GET /api/v1/tenants/{tenantId}/permissions` | Lists implemented permission catalog; requires `ROLE_READ`. |
| `POST /api/v1/tenants/{tenantId}/roles` | Creates a role with permissions actor holds; requires `ROLE_MANAGE`; returns 201. |
| `PUT /api/v1/tenants/{tenantId}/roles/{roleId}/permissions` | Replaces a role’s permissions, limited to actor-held permissions. |
| `POST /api/v1/tenants/{tenantId}/memberships/{membershipId}/roles` | Assigns a role scoped to the same tenant; requires `ROLE_MANAGE`. |
| `DELETE /api/v1/tenants/{tenantId}/memberships/{membershipId}/roles/{roleId}` | Removes a membership role; protects the last active tenant admin; returns 204. |

Built-in tenant roles are `TENANT_ADMIN`, `WORKFLOW_ADMIN`, `MANAGER`, `EMPLOYEE`, and `AUDITOR`. Permission codes are `TENANT_READ`, `TENANT_UPDATE`, `MEMBERSHIP_READ`, `MEMBERSHIP_MANAGE`, `ROLE_READ`, `ROLE_MANAGE`, `EMPLOYEE_READ`, `EMPLOYEE_CREATE`, `EMPLOYEE_UPDATE`, and `EMPLOYEE_STATUS_MANAGE`. Global user identities are supported, but tenant role assignment is tenant-scoped to match the V2 composite foreign key.

## Employee APIs

| Method and path | Behavior / authorization |
|---|---|
| `POST /api/v1/tenants/{tenantId}/employees` | Creates a profile for an active membership; requires `EMPLOYEE_CREATE`; returns 201. |
| `GET /api/v1/tenants/{tenantId}/employees/{employeeId}` | Reads a profile; `EMPLOYEE_READ` or own profile. |
| `GET /api/v1/tenants/{tenantId}/employees?search=&department=&status=&page=0&size=20&sort=employeeNumber&direction=asc` | Paginated, filterable, searchable employee directory; requires `EMPLOYEE_READ`. |
| `PUT /api/v1/tenants/{tenantId}/employees/{employeeId}` | Updates profile and manager; requires `EMPLOYEE_UPDATE`. |
| `PATCH /api/v1/tenants/{tenantId}/employees/{employeeId}/status` | Activates/deactivates profile; requires `EMPLOYEE_STATUS_MANAGE`. |

Page size is bounded to 100. Employee search is bounded to 100 characters; supported sort fields are allowlisted. Manager links must be active, same-tenant, non-self, and acyclic.

Errors use centralized JSON structures. Validation failures return 400 with `VALIDATION_ERROR` and field errors; disabled registration returns 403 `REGISTRATION_DISABLED`; duplicate registration conflicts use a generic 409; invalid login returns generic 401 `INVALID_CREDENTIALS`; missing authentication returns 401 `UNAUTHORIZED`; denied method authorization returns structured 403. Cross-tenant or inaccessible resources are generally hidden with 404. Workflow, approval, notification, audit, and document APIs are not implemented.
