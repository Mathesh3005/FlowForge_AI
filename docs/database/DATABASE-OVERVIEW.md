# Database Overview

PostgreSQL is configured with environment-backed connection properties. Flyway is enabled at `classpath:db/migration`; Hibernate uses `ddl-auto=validate` and Open Session in View is disabled. IDs are UUIDs. The Phase 4.1 Maven verification used Testcontainers PostgreSQL 18.7 and applied/validated all ten migrations.

The schema includes global `users`; tenant tables and memberships/RBAC; employee directory; workflow definitions, versions, steps, and transitions; workflow runtime instances/executions/attempts; approval tasks/decisions; notifications; and audit logs. Runtime entity/repository mappings now cover V5/V6 tables. Workflow start/dispatch and approval orchestration remain pending. See `MIGRATION-HISTORY.md` for migration scope.

Credentials are supplied with `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`; do not commit secrets. Applied migrations V1–V9 were preserved. V10 adds `workflow_instances.context_data`, `step_executions.lease_token`, and runtime/approval permissions and grants. Hibernate remains `validate`. Future schema changes must use a new Flyway migration and be verified against PostgreSQL.
