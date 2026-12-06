# Known Issues and Limitations

- Tenant APIs allow any authenticated user to self-provision a tenant; there is no separate platform-operator approval or global tenant-creation permission.
- Registration is disabled by default and requires `FLOWFORGE_REGISTRATION_ENABLED=true` to enable.
- The session cookie `Secure` property defaults to false for local development; production must explicitly set `SESSION_COOKIE_SECURE=true` behind HTTPS.
- No email verification, password reset/change, multi-factor authentication, login throttling, lockout workflow, or account recovery flow is implemented.
- Invitations require an already registered active user and do not send email or notification; invite acceptance is performed by that user after authentication.
- The schema allows `roles.tenant_id` to be null, but the V2 composite foreign key for `membership_roles` requires the role tenant to match the membership tenant. Tenant RBAC therefore lists and assigns tenant-scoped roles only; global role assignment is not supported.
- Workflow permissions are seeded for `WORKFLOW_ADMIN`; workflow-run reads return full input/context/output to authorized readers, so tenants must limit `WORKFLOW_RUN_READ` when runs may contain sensitive data. Per-step execution and attempt history is persisted but has no read API.
- Workflow definition, runtime, and approval services/APIs are implemented. Notifications, audit-event capture, and document management do not have backend behavior in this milestone.
- Formal security review remains incomplete; the passing 2026-12-06 backend verification does not constitute a complete security assessment or establish production readiness.
- Maven reports optional repository metadata 401 warnings and Java/Mockito instrumentation deprecation warnings during verification; the warnings did not fail the build.
- Frontend browser E2E is not configured (no Playwright/Cypress setup); Phase 5.8 live checks exercised HTTP through the Vite proxy, not the React UI in a browser. Session invalidation on logout was verified, but idle-timeout expiration was not driven in a live session.
- The production frontend build emits a non-fatal chunk-size warning: the main minified JavaScript bundle is 736.88 kB versus Vite's 500 kB advisory threshold. This was not addressed as an unrelated optimization task.
