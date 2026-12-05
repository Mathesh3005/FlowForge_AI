# Package Structure

Current Java sources under `backend/src/main/java/com/flowforge/backend/`:

```text
common/config/       PasswordConfig, SecurityConfig
common/dto/          PageResponse
common/exception/    API errors, exception handlers, auth/access-denied handlers
common/security/     TenantAuthorization
common/tenant/       TenantAccessService
identity/config/     IdentityProperties
identity/controller/ IdentityController (includes membership summaries)
identity/dto/        Login, registration, current-user, and CSRF DTOs
identity/entity/     User, UserStatus
identity/exception/  IdentityException
identity/repository/ UserRepository
identity/service/    IdentityService, IdentityPrincipal, IdentityUserDetailsService
tenant/              Tenant controller, DTO, entity/status, repository, service
membership/          Membership controller, DTO, entity/status, repository, service
rbac/                RBAC controller, DTO, entities, repositories, service
employee/            Employee controller, DTO, entity/status, repository, service
```

Tests are organized under `backend/src/test/java/com/flowforge/backend/{identity,tenant,membership,rbac,employee,integration}`. PostgreSQL integration tests share `integration/PostgresIntegrationTest` and `AuthenticatedApiIntegrationTest`. Workflow, execution, approval, notification, audit, and document packages are intentionally not populated before implementation.
