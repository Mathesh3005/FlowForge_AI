# Approval Engine

**Status: IN_PROGRESS — persistence foundation verified.** JPA entities, status guards, and tenant-scoped repositories now map the existing V6 approval-task and decision tables. V10 seeds `APPROVAL_TASK_READ` and `APPROVAL_DECIDE` and grants them to built-in tenant roles. PostgreSQL persistence is covered by the Phase 4.1 Testcontainers test.

Not yet implemented: assignment resolution, task inbox/read/decision APIs, approval authorization, atomic decision/resumption, rejection behavior, expiry, self-approval policy, and approval lifecycle tests. Existing workflow configuration currently supports `REQUESTER_MANAGER`; role-based assignment behavior remains unimplemented.
