# Database Overview

PostgreSQL is configured with environment-backed connection properties. Flyway is enabled at `classpath:db/migration`; Hibernate uses `ddl-auto=validate` and Open Session in View is disabled. IDs are UUIDs. The successful Maven verification run used Testcontainers PostgreSQL 18.7 and applied/validated all eight migrations.

The schema includes global `users`; tenant tables and memberships/RBAC; employee directory; workflow definitions, versions, steps, and transitions; workflow runtime instances/executions/attempts; approval tasks/decisions; notifications; and audit logs. Tenant, Membership, RBAC, and Employee services now use V1–V3 tables; V8 seeds their permission catalog/tenant roles. Workflow and later tables remain schema-only. See `MIGRATION-HISTORY.md` for migration scope.

Credentials are supplied with `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`; do not commit secrets. Applied migrations V1–V7 were preserved; V8 is additive and seeds initial permission/role grants without changing table structure. Hibernate remains `validate`. Future schema changes must use a new Flyway migration and be verified against PostgreSQL.
