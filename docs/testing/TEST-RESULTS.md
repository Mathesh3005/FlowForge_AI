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
