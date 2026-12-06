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

## 2026-12-06 — Workflow runtime and approval final audit

- Command: `.\mvnw.cmd clean verify` (run from `backend`).
- Result: **PASS**, exit code 0; Maven reported `BUILD SUCCESS` and packaged the backend.
- Tests: **62 passed, 0 failures, 0 errors, 0 skipped** across 17 Surefire test sets: 25 unit tests, 36 integration tests, and 1 application-context test. `WorkflowInstanceIntegrationTest` passed 18/18.
- Database: PostgreSQL Testcontainers integration tests passed; Flyway applied/validated V1–V11 and Hibernate schema validation passed. Migrations V1–V10 were not modified.
- Regression coverage includes cancellation racing a claimed worker, cancellation/approval serialization, and whitespace-only approval comments being stored as absent. Existing workflow and approval integration coverage also passed.
- Formal security review remains in progress. Passing tests do not constitute a complete security assessment or establish production readiness; known scope limitations are documented in `../implementation/KNOWN-ISSUES.md` and `../implementation/PENDING-WORK.md`.

## 2026-12-06 — Phase 5.8 full frontend/backend verification

### Backend verification

- Command: `.\mvnw.cmd clean verify` (run from `backend`).
- Result: **PASS**, Maven `BUILD SUCCESS`.
- Tests: **62 passed, 0 failures, 0 errors, 0 skipped** (25 unit, 36 integration, 1 application-context test).
- Database: Testcontainers started PostgreSQL 18 Alpine; Flyway validated 11 migrations (V1–V11), and Hibernate schema validation passed. The already-applied V11 migration was not modified.
- Coverage includes authentication/session and CSRF, tenant isolation and RBAC, workflow definition/versioning/validation and publication, execution start/read/cancel, approval decisions, and cancellation/concurrency cases.
- Non-fatal warnings: optional Flyway/Maven repository metadata requests returned 401; Java agent and Lombok instrumentation deprecation notices appeared.

### Frontend verification

- `npm run lint`: **PASS**.
- `npm run typecheck`: **PASS**.
- `npm test`: final rerun **PASS**, 66 tests across 7 files. The first run, while Maven was building concurrently, had one timeout in the authentication redirect test (65/66); the test passed when run alone and the full suite passed on rerun.
- `npm run build`: **PASS**. Vite emitted a non-fatal warning because the minified JavaScript bundle is 736.88 kB, above its 500 kB advisory threshold (234.37 kB gzip).
- Frontend tests are unit/component tests with controlled API adapters; they are not live backend tests.

### Live API integration

- Ran the packaged Spring Boot application and Vite development server against a newly created disposable PostgreSQL 18 Alpine container bound to loopback. All test records used `example.invalid` accounts; neither the configured local database nor production data was used. The temporary server processes, container, and logs were stopped/removed after verification.
- Calls made through Vite's `/api` proxy passed for unauthenticated access (401), registration and login, restored session, dynamic CSRF, missing-CSRF rejection (403), tenant/workflow creation and metadata update, draft definition save and graph validation, publish and published-definition immutability (409), execution history/details and eligible cancellation, approval inbox/detail/approve/reject/decision history, insufficient access (403), cross-tenant resource isolation (404), and logout invalidation (401).
- This was HTTP/API integration through the frontend proxy, not a browser exercise of React pages.

### Browser E2E and limits

- Browser E2E: **NOT RUN**. No Playwright/Cypress/browser-test configuration or dependencies are present; no browser runtime was downloaded.
- Live checks verified logout invalidation but did not wait for an idle session timeout. Formal security review remains in progress. These results do not establish production readiness.
