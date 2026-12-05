# Changelog

## 2026-12-05

- Implemented Tenant, Membership, tenant-scoped RBAC, and Employee APIs/services with DTO validation, transactional persistence, tenant authorization, and unit/PostgreSQL integration tests.
- Added Flyway V8 to seed operation-specific permissions and per-tenant built-in roles; V1–V7 remain unchanged.
- Added PostgreSQL 18 Testcontainers test support and integration coverage; focused suite passed (5 tests) with all eight migrations applied.
- Full backend `clean verify` passed: 22 tests (9 unit, 12 integration, 1 application-context), no failures/errors/skips; Flyway applied and validated V1–V8.
- Corrected `/api/v1/auth/me` documentation and behavior to report the authenticated user’s memberships, role codes, and active-membership permissions.

- Verified the Identity registration and session-authentication slice with the complete Maven `clean verify` lifecycle (11 tests passing).
- Added explicit Spring Security `AuthenticationManager` exposure and corrected test imports for Spring Boot 4 / Jackson 3.
- Added architecture, implementation, module, API, database, testing, and deployment documentation without modifying the existing PRD/SRS/TRD/database design/API contract documents or migrations V1–V7.
- Recorded remaining schema-only modules and the still-in-progress formal security review as pending.
