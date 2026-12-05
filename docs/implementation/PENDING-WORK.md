# Pending Work

- Complete security review of Identity, including throttling/lockout policy, session-cookie production defaults, logout behavior, and CSRF-negative cases.
- Complete formal security review of Identity, tenant boundaries, membership transitions, RBAC delegation, and employee access.
- Add outbound invitation delivery and invitation flow for users who have not registered; current invitations target an existing active global user.
- Decide whether global platform roles need membership assignment; V2 currently enforces tenant-matched roles in `membership_roles`, so tenant APIs intentionally operate only on tenant-scoped roles.
- Implement workflow definition/version CRUD, publication and validation, followed by a safe dynamic execution engine, condition/parallel behavior, retry, and recovery.
- Implement human approval services, notification delivery, and audit event capture using the existing schema.
- Implement document management and asynchronous messaging; no module behavior is present for these features.
- Continue adding integration/security coverage and updating module documentation as workflow, execution, approval, notification, audit, document, and messaging modules are implemented.
- Complete deployment and monitoring configuration and verify against supported environments.
- Keep AI capabilities deferred as required.
