# Identity and Authentication

## Purpose and status

Provides global user registration, email verification, database-backed login throttling, and session-based authentication, and exposes the authenticated user's active tenant membership/role/permission summaries. The implemented scope is `VERIFIED` by unit and integration tests; a complete security review remains outstanding.

## Architecture and packages

The controller accepts/returns DTOs in `identity/controller` and `identity/dto`; business logic is in `identity/service`; the `User` entity and `UserRepository` persist to PostgreSQL. Shared password encoding, security filters, and API exception handling are under `common/config` and `common/exception`.

Classes present include `IdentityController`, `IdentityService`, `EmailVerificationService`, `LoginThrottleService`, `AuthenticationAuditService`, their request/configuration and persistence types, and the shared session/CSRF security components. The controller exposes registration, login, email verification/resend, logout, current-user, membership-summary, and CSRF operations.

## Persistence and business rules

Email is trimmed and lower-cased with `Locale.ROOT`, limited to 320 characters, and checked for a basic email shape. Display names are trimmed and limited to 160 characters. Passwords require at least 12 characters and at most 72 UTF-8 bytes for BCrypt. Duplicate email conflicts are returned generically. Passwords use BCrypt work factor 12 and are not returned by API DTOs. Email verification uses random, expiring, single-use tokens stored by hash; successful delivery depends on the configured email sender.

## API

The routes are `GET /api/v1/auth/csrf`; `POST /api/v1/auth/register`, `/login`, `/verify-email`, `/resend-verification`, and `/logout`; and `GET /api/v1/auth/me`, `/me/memberships`. Registration, login, verification, and resend are public entry points; logout and current-user routes require authentication. All unsafe requests require CSRF. Registration requires `flowforge.identity.registration-enabled=true`, which defaults to false. Login establishes and persists a session security context and rotates an existing session ID.

## Validation and security

Bean Validation applies to request DTOs, with service-level validation for internal callers. Spring Security uses an HTTP session, `IF_REQUIRED` session policy, session-fixation protection, cookie-backed CSRF tokens, and centralized unauthorized/forbidden responses. The session cookie is HTTP-only and SameSite=Lax; the Secure flag is configurable and defaults false for local use. Login throttling stores HMAC hashes of normalized email/source buckets rather than the raw pair. Repeated failures for a pair trigger a bounded delay; excessive requests from one source return 429. Failure responses do not disclose whether an email is registered.

## Tests and limitations

Test sources cover identity service/authentication, registration policy, email verification (`EmailVerificationServiceTest` and `EmailVerificationLockOrderIntegrationTest`), and throttling (`LoginThrottlingIntegrationTest`). This is a source inventory, not a claim that tests were run during this documentation update.

`GET /api/v1/auth/me` and successful login return membership summaries populated from membership/role tables, including tenant ID/name, membership ID/status, role codes, and permission codes only for active memberships; `/me/memberships` returns paginated summaries. Email verification and login throttling are implemented. Password reset/change, MFA, and account recovery are not implemented, and a complete dedicated security review remains outstanding. See `../api/API-DOCUMENTATION.md` for route behavior.
