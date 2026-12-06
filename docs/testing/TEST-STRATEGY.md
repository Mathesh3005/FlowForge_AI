# Test Strategy

- Keep fast unit tests for business rules, normalization, validation, and error mapping.
- Use Spring integration tests for HTTP behavior, security filters, session/CSRF behavior, JPA mappings, and Flyway/PostgreSQL compatibility.
- Verify UUID identity, tenant isolation, RBAC authorization, transaction rollback, and negative/unauthorized paths as those modules are implemented.
- Run `.\mvnw.cmd clean verify` from `backend` for the required full backend verification; never mark a module verified without its relevant tests passing.
- Do not assert feature behavior based only on migration presence. Record exact outcomes and known environment warnings in `TEST-RESULTS.md`.

## Workflow definition, versioning, validation, and transitions

- Unit-test graph validation for start/end counts, reachability, endpoint validity, DAG-only cycle rejection, step configuration, condition shape, duplicate routes, and transition-priority conflicts.
- Use PostgreSQL Testcontainers integration tests for tenant-scoped workflow CRUD/archive, authorization, draft numbering/history/lifecycle, published immutability, concurrent publication, and transition create/update/delete and conflict handling.
- Record targeted versus full-suite results separately; a targeted workflow pass does not imply full backend verification.

## Test categories and frontend/backend integration

Keep the evidence categories separate when reporting results:

- **Unit/component tests:** frontend Vitest tests cover client, auth, routing,
  and page behavior with controlled API adapters; backend JUnit unit tests
  cover validation, state, and service rules. These do not prove live API
  compatibility.
- **Backend integration tests:** Spring `MockMvc` tests use real application
  configuration, PostgreSQL Testcontainers, and Flyway migrations to verify
  HTTP security, session/CSRF behavior, tenant/RBAC rules, workflow lifecycle,
  execution, approval decisions, and concurrency.
- **Live API integration:** when Docker is available, use a newly created,
  disposable PostgreSQL container and point a locally launched Spring Boot
  process at it with explicit local-only datasource settings. Run Vite with
  its API proxy pointed at that backend and use test-only accounts. Verify
  HTTP calls through the proxy, then stop both processes and remove the
  disposable database. Do not reuse the developer's configured database or
  production data.
- **Browser E2E:** run only when a browser-test setup is present. API proxy
  checks are not browser E2E and must not be reported as UI interaction
  coverage.

For the full backend suite, run `.\mvnw.cmd clean verify` from `backend`. For
the frontend, run `npm run lint`, `npm run typecheck`, `npm test`, and
`npm run build` from `frontend`. Record tool output, test counts, migration
versions, and environment limitations in `TEST-RESULTS.md`.
