# Workflow Definitions and Validation

**Status: IMPLEMENTED (definition, versioning, validation, and transition management).** Tenant-scoped workflow APIs support metadata CRUD/search, activation/archive, draft version history and lifecycle, whole-definition draft updates, graph validation, and draft-only transition CRUD.

Permissions are enforced through the existing tenant membership and RBAC modules. Published versions are immutable; version numbering and publication use database locking and uniqueness constraints. Graphs must have one `START`, at least one `END`, fully reachable nodes, valid transitions/configurations, and no cycles. Conditional transitions use a restricted declarative JSON shape; arbitrary user-provided code is never executed.

The workflow definition APIs do not execute workflow instances. Instance execution, approval orchestration, AI/LLM behavior, and related integrations remain out of scope for this module milestone. See `docs/api/API-DOCUMENTATION.md` and `docs/testing/TEST-RESULTS.md` for implemented routes and verification evidence.
