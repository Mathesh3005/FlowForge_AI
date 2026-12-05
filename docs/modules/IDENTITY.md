# Identity and Authentication

## Purpose and status

Provides global user registration and session-based authentication, and exposes the authenticated user’s active tenant membership/role/permission summaries. The implemented scope is `VERIFIED` by unit and integration tests; a complete security review remains outstanding.

## Architecture and packages

The controller accepts/returns DTOs in `identity/controller` and `identity/dto`; business logic is in `identity/service`; the `User` entity and `UserRepository` persist to PostgreSQL. Shared password encoding, security filters, and API exception handling are under `common/config` and `common/exception`.

Classes present: `IdentityController`, `IdentityProperties`, `LoginRequest`, `RegistrationRequest`, `RegistrationResponse`, `CurrentUserResponse`, `CsrfTokenResponse`, `User`, `UserStatus`, `IdentityException`, `UserRepository`, `IdentityService`, `IdentityPrincipal`, `IdentityUserDetailsService`, `PasswordConfig`, `SecurityConfig`, `ApiExceptionHandler`, `ApiAccessDeniedHandler`, `ApiAuthenticationEntryPoint`, `ApiErrorResponse`, and `ApiErrors`. This milestone modified `SecurityConfig` to expose `AuthenticationManager`; Jackson/MockMvc test imports were aligned to Boot 4 APIs.

## Persistence and business rules

Uses `users` from Flyway V1; no Identity migration was added or changed. Registration and email lookup are transactional; email lookup is read-only. Email is trimmed and lower-cased with `Locale.ROOT`, limited to 320 characters and checked for a basic email shape. Display name is trimmed and limited to 160 characters. Passwords require at least 12 characters and at most 72 UTF-8 bytes for BCrypt. Duplicate email conflicts are returned generically. Passwords are encoded with BCrypt work factor 12 and are never returned by API DTOs.

## API

`POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `POST /api/v1/auth/logout`, `GET /api/v1/auth/me`, and `GET /api/v1/auth/csrf`. All unsafe requests require CSRF. Registration requires `flowforge.identity.registration-enabled=true`; the default is false. Login establishes and persists a session security context and rotates an existing session ID.

## Validation and security

Bean Validation applies to request DTOs; service-level validation also protects internal callers. Spring Security uses an HTTP session, `IF_REQUIRED` session policy, session fixation protection, cookie-backed CSRF tokens, and centralized unauthorized/forbidden responses. Passwords use BCrypt. The session cookie is HTTP-only and SameSite=Lax; the Secure flag is configurable and defaults false for local use.

## Tests and limitations

`IdentityServiceTest`: 3 unit tests pass. `IdentityAuthenticationIntegrationTest`: registration, login/current-user, invalid credentials, invalid registration, unauthenticated access, and CSRF token tests pass. `IdentityRegistrationPolicyIntegrationTest`: disabled-by-default registration test passes. Identity’s 10 unit/HTTP tests pass as part of the full 22-test suite; Flyway applied and validated V1–V8 against Testcontainers PostgreSQL 18.7.

`GET /api/v1/auth/me` and successful login return membership summaries populated from membership/role tables, including tenant ID/name, membership ID/status, role codes, and permission codes only for active memberships. Email verification, recovery, MFA, throttling/lockout, and a complete dedicated security review are not implemented. See `../api/API-DOCUMENTATION.md` for request/response behavior.
