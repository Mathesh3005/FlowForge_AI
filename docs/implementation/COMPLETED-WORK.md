# Completed Work

## Identity, Tenant, Membership, RBAC, and Employee (current scope)

- Added/maintained DTO-based registration, login, logout, current-user, and CSRF endpoints under `/api/v1/auth`.
- Registration normalizes email and display name, enforces input limits, rejects duplicate emails, stores a BCrypt hash, and is disabled by default unless `FLOWFORGE_REGISTRATION_ENABLED=true`.
- Session-backed authentication saves the security context; a pre-existing session ID is rotated on login. CSRF is enabled for unsafe methods.
- Central API error handling returns generic invalid-credentials responses and structured validation errors.
- Added an explicit `AuthenticationManager` bean so the configured Identity `UserDetailsService` is available to the login controller.
- Aligned Jackson and MockMvc test imports with Spring Boot 4 / Jackson 3 APIs.
- Identity reads memberships, roles, and active-membership permissions into `/api/v1/auth/me` summaries.
- Tenant lifecycle supports authenticated self-provisioning, an active owner membership with `TENANT_ADMIN`, accessible-tenant pagination, scoped reads/updates, suspension, and activation.
- Membership management supports invitations for existing active global users, acceptance by the invited user, status transitions, pagination, and soft removal without deleting membership history or business records.
- RBAC seeds the permission catalog and five tenant-scoped built-in roles; method-level authorization checks an active tenant membership and database-backed permission. Custom role permissions are limited to permissions held by the actor; tenant role assignment is tenant validated.
- Employee APIs support tenant-scoped create/read/update, search/filter/pagination/sorting, status activation/deactivation, unique tenant employee numbers, active membership checks, and same-tenant acyclic manager assignments.
- Schema: V1 `tenants`/`users`; V2 `tenant_memberships`/RBAC tables; V3 `employees`; V8 adds initial permission/role grants without changing V1–V7.
- PostgreSQL Testcontainers integration coverage: 5 tenant/membership/RBAC/employee tests passed against PostgreSQL 18.7; the full `clean verify` passed all 22 tests and applied/validated V1–V8. Detailed counts and warnings are recorded in `../testing/TEST-RESULTS.md`.
- Unit tests cover tenant access, membership rules, RBAC delegation, and employee validation; integration tests cover tenant/membership/RBAC and employee behavior.

See `../modules/IDENTITY.md`, `../modules/TENANT-MANAGEMENT.md`, `../modules/MEMBERSHIP-MANAGEMENT.md`, `../modules/RBAC.md`, `../modules/EMPLOYEE-MANAGEMENT.md`, `../api/API-DOCUMENTATION.md`, and `../testing/TEST-RESULTS.md` for implementation details and limitations.
