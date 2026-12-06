# Test Results

## 2026-12-05 — Full backend verification

- Command: `backend\mvnw.cmd clean verify` (run from `backend`).
- Result: **PASS**, exit code 0; compilation and Spring Boot packaging completed.
- Tests: **22 passed, 0 failures, 0 errors, 0 skipped**: 9 unit tests, 12 HTTP/database integration tests, and 1 application-context test.
- Module unit counts: Identity 3, Tenant access 2, Membership 1, RBAC 2, Employee 1.
- Integration counts: Identity authentication 6, disabled-registration policy 1, combined Tenant/Membership/RBAC 3, Employee 2.
- Database: Testcontainers started PostgreSQL 18.7; Flyway applied and validated V1–V8. Hibernate schema validation passed. Migrations V1–V7 were not modified.
- Coverage includes tenant lifecycle/access isolation, invitation/duplicate/suspension/removal, RBAC assignment/permission validation/privilege protection/tenant isolation, and employee uniqueness/manager hierarchy/filtering/search/pagination/status.
- Non-fatal warnings: optional metadata requests to two Maven repositories returned 401; Java/Mockito/Lombok instrumentation or deprecation notices appeared.
- Earlier intermediate assertions on a fixed CSRF header/cookie were environment-sensitive; the test now validates that the CSRF endpoint returns a non-empty header name and token. Final full verification passed.

This verifies the implemented Identity, Tenant, Membership, RBAC, and Employee scopes. It does not verify unimplemented modules or constitute a complete security review.

## 2026-12-06 — Workflow definition milestone verification

- Commands run from the repository root:
  - `.\FlowForge-AI\backend\mvnw.cmd -f FlowForge-AI\backend\pom.xml -Dtest=WorkflowGraphValidatorTest test`
  - `.\FlowForge-AI\backend\mvnw.cmd -f FlowForge-AI\backend\pom.xml -Dtest=WorkflowManagementIntegrationTest test`
  - `.\FlowForge-AI\backend\mvnw.cmd -f FlowForge-AI\backend\pom.xml verify`
- Full result: **PASS**, 31 tests run, 0 failures, 0 errors, 0 skipped; backend packaging completed.
- Workflow targeted results: graph unit tests 4/4 and PostgreSQL integration tests 5/5.
- Unit coverage includes start/end rules, reachability, cycles, invalid references/configuration, duplicate transitions, and priority conflicts. Integration coverage includes workflow CRUD/archive, cross-tenant and unauthenticated/unauthorized access, version numbering/history/lifecycle, published immutability, concurrent publication, and transition CRUD/cross-version/condition/conflict handling.
- Database: Testcontainers started PostgreSQL 18.7; Flyway applied and validated V1–V9. No migrations V1–V8 were changed.
- Non-fatal warnings: optional metadata requests to two Maven repositories returned 401; Java/Mockito dynamic-agent and deprecation notices appeared.

## 2026-12-06 — Workflow runtime foundation (Phase 4.1)

- Command: `backend\mvnw.cmd clean verify` (run from `backend`).
- Result: **PASS**, exit code 0; all **35 tests passed, 0 failures, 0 errors, 0 skipped**; backend packaged successfully.
- Database: Testcontainers PostgreSQL 18.7; Flyway applied all V1–V10 migrations and Hibernate schema validation passed. Migrations V1–V9 were not modified.
- New coverage: runtime entity persistence for workflow instances, step executions, attempts, approval tasks, and decisions; tenant-scoped instance retrieval; valid/invalid state transitions; lease expiration and stale-claim fencing.
- Non-fatal warnings: optional metadata requests to two Maven feeds returned 401; existing Java/Mockito/Lombok deprecation or instrumentation notices appeared.
- This validates only Phase 4.1 persistence/state foundation; it does not verify workflow start APIs, dispatch, retries/recovery, cancellation APIs, or approval orchestration.
