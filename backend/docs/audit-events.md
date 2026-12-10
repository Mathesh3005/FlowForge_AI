# Tenant audit events

## Access policy

- `TENANT_ADMIN` and `AUDITOR` roles receive `AUDIT_READ`; other application roles do not.
- The read API requires that permission for the tenant in the URL, and every repository page is filtered by that tenant ID.
- Events are append-only in application code and protected by database triggers against `UPDATE`, `DELETE`, and `TRUNCATE`. No application endpoint exposes mutation or purge operations.
- Metadata is allowlisted. Passwords, tokens, API keys, email addresses, prompts, comments, and execution payloads are not stored.
- Audit read responses expose actor type and the tenant membership ID when available; `SYSTEM` events are distinguished from user-attributed events.
- The append-only trigger protects against ordinary application DML, not a privileged database owner or superuser. Production should use a runtime database role that does not own the schema/tables and lacks trigger-management, DDL, and migration privileges; migrations should run under a separate deployment role with audited access.

## Retention policy

Events are retained indefinitely by default; there is no automatic expiration or application purge job. This avoids losing audit evidence before a legal hold or retention requirement is known. Any future archival or purge must be approved by the data owner and legal/compliance, performed by a database administrator under a documented change, and preserve a verifiable archive before removing rows.

## Transaction behavior

Business-event writes use the caller's transaction and fail the business operation if the audit insert fails. Workflow execution creation writes its event in the same `REQUIRES_NEW` transaction as the execution record. Authentication outcomes are recorded in a separate database transaction because HTTP session persistence is not part of a database transaction. Failed attempts against a known account are recorded as `SYSTEM` actor events targeting that user, not as actions by the user; unknown-user attempts have no tenant scope and are not written to this tenant-scoped log.