# Known Issues and Limitations

- Tenant APIs allow any authenticated user to self-provision a tenant; there is no separate platform-operator approval or global tenant-creation permission.
- Registration is disabled by default and requires `FLOWFORGE_REGISTRATION_ENABLED=true` to enable.
- The session cookie `Secure` property defaults to false for local development; production must explicitly set `SESSION_COOKIE_SECURE=true` behind HTTPS.
- No email verification, password reset/change, multi-factor authentication, login throttling, lockout workflow, or account recovery flow is implemented.
- Invitations require an already registered active user and do not send email or notification; invite acceptance is performed by that user after authentication.
- The schema allows `roles.tenant_id` to be null, but the V2 composite foreign key for `membership_roles` requires the role tenant to match the membership tenant. Tenant RBAC therefore lists and assigns tenant-scoped roles only; global role assignment is not supported.
- `WORKFLOW_ADMIN` currently has only `TENANT_READ`; workflow permissions are not seeded until workflow operations exist.
- Workflow/runtime/approval/notification/audit tables exist, but no corresponding application services/controllers exist yet. Document management has no backend implementation in this milestone.
- Dedicated security testing is incomplete; passing Identity tests do not constitute a full security review.
- Maven reports optional repository metadata 401 warnings and Java/Mockito instrumentation deprecation warnings during verification; the warnings did not fail the build.
