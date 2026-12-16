# Tenant Audit Events

**Status: IMPLEMENTED.** The backend writes tenant-scoped user and system events through `AuditEventService`; the supported event set is determined by the flows that call that service and is not a claim of complete compliance-event coverage.

## Write and read behavior

- `AuditEventService.recordUserEvent` and `recordSystemEvent` validate actor/target identity and stable event codes, sanitize metadata to an allowlist, attach a valid correlation ID when present, and persist the event.
- Business-event writes generally participate in the caller's transaction and fail that operation if the audit write fails. Workflow execution creation writes its event in the same `REQUIRES_NEW` transaction as the execution record. Authentication outcomes are recorded separately from HTTP session persistence.
- `GET /api/v1/tenants/{tenantId}/audit-events?page=0&size=50` returns a tenant-filtered page newest first. It requires `AUDIT_READ`; the current permission seed assigns that permission to tenant `TENANT_ADMIN` and `AUDITOR` roles. There is no API for changing or purging events.
- Metadata accepts only `status`, `membershipStatus`, `previousStatus`, `newStatus`, and `roleCode` values matching the stable-code pattern; `permissionCodes` lists of matching codes; positive integer `versionNumber`; `decision` values `APPROVED` or `REJECTED`; `outcome` values `SUCCEEDED` or `FAILED`; and `accessType` value `PAYLOAD_READ`. Other keys and invalid values are dropped. Known-account failed login events are `SYSTEM` events targeting the user; unknown-user attempts have no tenant scope and are not written to this tenant audit log.

## Immutability and database privileges

Migration V15 installs a trigger rejecting `UPDATE`, `DELETE`, and `TRUNCATE` on `audit_logs`. The Flyway `afterMigrate.sql` callback revokes all `flowforge_app` privileges on `audit_logs` and grants only `SELECT` and `INSERT`; the runtime role also has no privileges on `flyway_schema_history`. Keep the migration callback, trigger, and restricted runtime grants in place. The trigger protects against ordinary application DML, not a privileged database owner or superuser; the runtime application role must not own the schema/tables or have DDL/trigger-management authority.

## Retention and coverage

Events are retained indefinitely by default; there is no automatic expiration or application purge job. Any archival or purge requires approval from the data owner and legal/compliance, a documented administrative change, and a verifiable archive before rows are removed.

`AuditEventServiceTest` and `AuditEventIntegrationTest` provide unit and PostgreSQL-backed integration coverage for sanitization, tenant-scoped reads, append-only enforcement, transaction behavior, authentication outcomes, and sensitive-data exclusion. The integration test sources are evidence of intended coverage, not a substitute for a current test run or a complete formal security review. See [`backend/docs/audit-events.md`](../../backend/docs/audit-events.md) and [`API-DOCUMENTATION.md`](../api/API-DOCUMENTATION.md).
