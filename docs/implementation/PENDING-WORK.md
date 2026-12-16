# Pending Work

- Complete security review of Identity, including the implemented throttling policy, session-cookie production defaults, logout behavior, and CSRF-negative cases.
- Complete formal security review of Identity, tenant boundaries, membership transitions, RBAC delegation, and employee access.
- Add outbound invitation delivery and invitation flow for users who have not registered; current invitations target an existing active global user.
- Decide whether global platform roles need membership assignment; V2 currently enforces tenant-matched roles in `membership_roles`, so tenant APIs intentionally operate only on tenant-scoped roles.
- Complete formal security review of workflow execution, approvals, tenant boundaries, authorization, sensitive run-data access, and concurrency behavior.
- Extend the bounded step/attempt evidence API only if broader history or pagination is required by product/API scope.
- Decide whether parallel workflow fan-out and join synchronization are required; current execution runs one ready step at a time.
- Complete formal security/privacy review of audit-event coverage, retention, tenant access, and append-only database protection; audit writing and read APIs are already implemented.
- Implement notification delivery using the existing schema; notification APIs, persistence behavior, and delivery are not implemented.
- Implement document management and asynchronous messaging if required; no module behavior is present for these features.
- Continue adding integration/security coverage and updating module documentation as remaining capabilities are specified and implemented.
- Complete deployment and monitoring configuration and verify against supported environments.
- Review AI data-processing policy, provider terms, and network-egress requirements before enabling external provider calls.
