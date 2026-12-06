# Pending Work

- Complete security review of Identity, including throttling/lockout policy, session-cookie production defaults, logout behavior, and CSRF-negative cases.
- Complete formal security review of Identity, tenant boundaries, membership transitions, RBAC delegation, and employee access.
- Add outbound invitation delivery and invitation flow for users who have not registered; current invitations target an existing active global user.
- Decide whether global platform roles need membership assignment; V2 currently enforces tenant-matched roles in `membership_roles`, so tenant APIs intentionally operate only on tenant-scoped roles.
- Complete formal security review of workflow execution, approvals, tenant boundaries, authorization, sensitive run-data access, and concurrency behavior.
- Add a read API for persisted per-step execution and attempt history if it is required by product/API scope.
- Decide whether parallel workflow fan-out and join synchronization are required; current execution runs one ready step at a time.
- Implement notification delivery and audit-event capture using the existing schema.
- Implement document management and asynchronous messaging if required; no module behavior is present for these features.
- Continue adding integration/security coverage and updating module documentation as remaining capabilities are specified and implemented.
- Complete deployment and monitoring configuration and verify against supported environments.
- Keep AI capabilities deferred as required.
