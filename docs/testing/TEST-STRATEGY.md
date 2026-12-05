# Test Strategy

- Keep fast unit tests for business rules, normalization, validation, and error mapping.
- Use Spring integration tests for HTTP behavior, security filters, session/CSRF behavior, JPA mappings, and Flyway/PostgreSQL compatibility.
- Verify UUID identity, tenant isolation, RBAC authorization, transaction rollback, and negative/unauthorized paths as those modules are implemented.
- Run `..\mvnw.cmd clean verify` from `backend` for the required full backend verification; never mark a module verified without its relevant tests passing.
- Do not assert feature behavior based only on migration presence. Record exact outcomes and known environment warnings in `TEST-RESULTS.md`.
