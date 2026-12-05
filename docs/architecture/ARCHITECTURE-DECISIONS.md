# Architecture Decisions

| Decision | Rationale / status |
|---|---|
| Modular monolith | One backend deployment with feature-oriented packages; no service decomposition is implemented. |
| Java 21 and Spring Boot 4.2.0 | Versions configured by `backend/pom.xml`. |
| PostgreSQL with Flyway | Versioned SQL owns schema; existing migrations V1–V7 are preserved. |
| Hibernate schema validation | `ddl-auto=validate` detects entity/schema mismatches without schema mutation. |
| UUID identifiers | Current Identity entity and migrations use UUID identifiers. |
| Session-based authentication | Login persists the security context in an HTTP session; no token authentication is implemented. |
| CSRF protection | Cookie CSRF token repository protects unsafe browser requests. |
| BCrypt password encoding | `PasswordConfig` uses BCrypt work factor 12; registration enforces the BCrypt byte input limit. |
| Jackson 3 API | Boot 4 supplies `tools.jackson.databind.ObjectMapper`; source and integration tests use this package rather than Jackson 2. |
| AI deferred | No AI-specific dependency or feature is part of the current core workflow milestone. |
