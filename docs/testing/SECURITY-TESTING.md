# Security Testing

Current automated coverage verifies BCrypt hash storage (not plaintext), sanitized user DTOs, generic invalid-login errors, unauthorized current-user access, CSRF token retrieval, and registration disabled by default. These checks pass as part of the 11-test suite.

Security review remains **IN_PROGRESS**. Missing coverage includes CSRF rejection, logout/session invalidation, session fixation behavior assertions, brute-force throttling/lockout, account recovery, authorization isolation, tenant boundary tests, and dependency/security scanning. Production must enable HTTPS and `SESSION_COOKIE_SECURE=true`; do not expose credentials in configuration or logs. No arbitrary user-supplied code execution is implemented.
