# Backend Architecture

The backend is organized as a single Spring Boot deployable with feature packages under `com.flowforge.backend`. Implemented Identity code separates controller, DTO, entity, repository, service, configuration, and module exception responsibilities. Shared security, password encoding, and API error handling live under `common`.

Implemented modules are Identity, Tenant, Membership, tenant-scoped RBAC, and Employee. Each exposes DTOs through MVC controllers and delegates business rules to transactional services and scoped Spring Data repositories. Workflow, runtime, approval, notification, audit, and document services remain unimplemented even where schema structures exist.

Persistence uses UUID primary keys and PostgreSQL. `spring.jpa.hibernate.ddl-auto=validate`, Flyway migrations under `classpath:db/migration`, disabled Open Session in View, constructor injection, DTO API boundaries, service-level transaction annotations, and tenant-scoped repository queries are current conventions. V1–V7 are unchanged; V8 seeds permissions and tenant roles. Testcontainers uses PostgreSQL for integration coverage. Use a new versioned migration for future schema changes.
