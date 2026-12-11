# Implemented API Documentation

This document describes only endpoints present in the backend and is the source of truth for current routes. `FlowForge_AI_API_Contract_v1.0.md` is a broader design contract and includes planned behavior that may not be implemented.

JSON requests use `Content-Type: application/json`. All unsafe methods require CSRF; obtain a token from `GET /api/v1/auth/csrf` and send it using the returned header name. All tenant APIs require the authenticated session and take tenant IDs in the route; every service/repository operation scopes reads and authorization by that tenant.

| Method and path | Access | Behavior |
|---|---|---|
| `GET /api/v1/auth/csrf` | Public | Returns `headerName` and a CSRF `token`. |
| `POST /api/v1/auth/register` | Public + CSRF | Requires registration enabled; accepts `displayName`, `email`, `password`; returns 201 with `userId`, normalized `email`, `status`. |
| `POST /api/v1/auth/login` | Public + CSRF | Accepts `email`, `password`; returns 200 current-user DTO and persists session authentication. Invalid credentials return generic 401. |
| `POST /api/v1/auth/logout` | Authenticated + CSRF | Invalidates the current security context/session; returns 204. |
| `GET /api/v1/auth/me` | Authenticated | Returns `id`, `displayName`, `email`, and membership summaries with tenant, status, role codes, and active-membership permission codes. |

Registration validates nonblank name/email/password, email shape and maximum length 320, display name maximum 160, and password minimum 12 characters. Service validation also caps BCrypt input at 72 UTF-8 bytes. Registration is disabled by default; configure `FLOWFORGE_REGISTRATION_ENABLED=true` to opt in.

## Tenant and Membership APIs

| Method and path | Behavior / authorization |
|---|---|
| `POST /api/v1/tenants` | Creates tenant and owner `TENANT_ADMIN` membership; returns 201. Any authenticated user can self-provision. |
| `GET /api/v1/tenants?page=0&size=20` | Paginated accessible tenants. |
| `GET /api/v1/tenants/{tenantId}` | Reads a tenant after active membership check. |
| `PUT /api/v1/tenants/{tenantId}` | Updates tenant name/slug; requires `TENANT_UPDATE`. |
| `POST /api/v1/tenants/{tenantId}/suspend` | Suspends an active tenant; requires `TENANT_UPDATE`. |
| `POST /api/v1/tenants/{tenantId}/activate` | Activates a suspended tenant; requires `TENANT_ADMIN`. |
| `POST /api/v1/tenants/{tenantId}/memberships/invitations` | Creates an invited membership for an existing active global user; requires `MEMBERSHIP_MANAGE`; returns 201. |
| `GET /api/v1/tenants/{tenantId}/memberships?page=0&size=20` | Paginated member list; requires `MEMBERSHIP_READ`. |
| `GET /api/v1/tenants/{tenantId}/memberships/{membershipId}` | Reads own membership or, with permission, another member. |
| `POST /api/v1/tenants/{tenantId}/memberships/{membershipId}/accept` | Invited user accepts their own invitation. |
| `PATCH /api/v1/tenants/{tenantId}/memberships/{membershipId}/status` | Changes allowed membership status; requires `MEMBERSHIP_MANAGE`. |
| `DELETE /api/v1/tenants/{tenantId}/memberships/{membershipId}` | Soft-removes membership; requires `MEMBERSHIP_MANAGE`; returns 204. |

## RBAC APIs

| Method and path | Behavior / authorization |
|---|---|
| `GET /api/v1/tenants/{tenantId}/roles` | Lists tenant roles; requires `ROLE_READ`. |
| `GET /api/v1/tenants/{tenantId}/permissions` | Lists implemented permission catalog; requires `ROLE_READ`. |
| `POST /api/v1/tenants/{tenantId}/roles` | Creates a role with permissions actor holds; requires `ROLE_MANAGE`; returns 201. |
| `PUT /api/v1/tenants/{tenantId}/roles/{roleId}/permissions` | Replaces a role’s permissions, limited to actor-held permissions. |
| `POST /api/v1/tenants/{tenantId}/memberships/{membershipId}/roles` | Assigns a role scoped to the same tenant; requires `ROLE_MANAGE`. |
| `DELETE /api/v1/tenants/{tenantId}/memberships/{membershipId}/roles/{roleId}` | Removes a membership role; protects the last active tenant admin; returns 204. |

Built-in tenant roles are `TENANT_ADMIN`, `WORKFLOW_ADMIN`, `MANAGER`, `EMPLOYEE`, and `AUDITOR`. Permission codes are `TENANT_READ`, `TENANT_UPDATE`, `MEMBERSHIP_READ`, `MEMBERSHIP_MANAGE`, `ROLE_READ`, `ROLE_MANAGE`, `EMPLOYEE_READ`, `EMPLOYEE_CREATE`, `EMPLOYEE_UPDATE`, and `EMPLOYEE_STATUS_MANAGE`. Global user identities are supported, but tenant role assignment is tenant-scoped to match the V2 composite foreign key.

## Employee APIs

| Method and path | Behavior / authorization |
|---|---|
| `POST /api/v1/tenants/{tenantId}/employees` | Creates a profile for an active membership; requires `EMPLOYEE_CREATE`; returns 201. |
| `GET /api/v1/tenants/{tenantId}/employees/{employeeId}` | Reads a profile; `EMPLOYEE_READ` or own profile. |
| `GET /api/v1/tenants/{tenantId}/employees?search=&department=&status=&page=0&size=20&sort=employeeNumber&direction=asc` | Paginated, filterable, searchable employee directory; requires `EMPLOYEE_READ`. |
| `PUT /api/v1/tenants/{tenantId}/employees/{employeeId}` | Updates profile and manager; requires `EMPLOYEE_UPDATE`. |
| `PATCH /api/v1/tenants/{tenantId}/employees/{employeeId}/status` | Activates/deactivates profile; requires `EMPLOYEE_STATUS_MANAGE`. |

Page size is bounded to 100. Employee search is bounded to 100 characters; supported sort fields are allowlisted. Manager links must be active, same-tenant, non-self, and acyclic.

## Workflow Definition APIs

Base path: `/api/v1/tenants/{tenantId}/workflows`. All routes require an authenticated session, active tenant membership, the listed permission, and CSRF protection for state-changing requests.

| Method and path | Permission | Behavior |
|---|---|---|
| `POST /api/v1/tenants/{tenantId}/workflows` | `WORKFLOW_CREATE` | Creates workflow metadata and initial empty draft version 1; trigger must be `MANUAL`; returns 201. |
| `GET /api/v1/tenants/{tenantId}/workflows?search=&status=&page=0&size=20&sort=updatedAt&direction=desc` | `WORKFLOW_READ` | Tenant-scoped search/filter and pagination. Status: `DRAFT`, `PUBLISHED`, `ARCHIVED`; size 1–100; supported sorts: `name`, `status`, `createdAt`, `updatedAt`. |
| `GET /api/v1/tenants/{tenantId}/workflows/{workflowId}` | `WORKFLOW_READ` | Returns workflow metadata and version summaries. |
| `PUT /api/v1/tenants/{tenantId}/workflows/{workflowId}` | `WORKFLOW_UPDATE` | Updates workflow name and description. |
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/activate` | `WORKFLOW_UPDATE` | Activates a workflow only when it has a published version. |
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/archive` | `WORKFLOW_UPDATE` | Archives workflow metadata. |
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions` | `WORKFLOW_UPDATE` | Creates a draft, optionally copying `sourceVersionId`; returns 201. |
| `GET /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions` | `WORKFLOW_READ` | Returns version history newest first. |
| `GET /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}` | `WORKFLOW_READ` | Returns version metadata, input schema, steps, and transitions. |
| `PUT /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/definition` | `WORKFLOW_UPDATE` | Replaces a draft version's trigger, input schema, metadata, steps, and transitions. |
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/ai-drafts` | `WORKFLOW_UPDATE` | Calls the configured internal AI service, validates the candidate, creates a new draft version without overwriting existing versions, and returns `WorkflowVersionResponse` with 201. |
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/validation` | `WORKFLOW_READ` | Returns `{valid, issues}` with deterministic graph/configuration validation results. |
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/publish` | `WORKFLOW_PUBLISH` | Validates and publishes atomically; published versions are immutable. |
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/retire` | `WORKFLOW_PUBLISH` | Retires a published version. |
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/transitions` | `WORKFLOW_UPDATE` | Creates a transition in a draft version; returns 201. |
| `PUT /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/transitions/{transitionId}` | `WORKFLOW_UPDATE` | Updates a transition in a draft version. |
| `DELETE /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/transitions/{transitionId}` | `WORKFLOW_UPDATE` | Deletes a transition in a draft version; returns 204. |

Workflow versions have unique, lock-allocated numbers and statuses `DRAFT`, `PUBLISHED`, or `RETIRED`; workflow definitions use `DRAFT`, `PUBLISHED`, or `ARCHIVED`. Only `MANUAL` triggers are supported. The input schema must be a JSON object; deeper JSON Schema evaluation is not implemented.

Graph validation requires exactly one `START`, at least one `END`, valid transition endpoints, all nodes reachable from `START`, and an acyclic graph. `START`, `CONDITION`, and `END` configurations must be empty. The current `TASK` handler is `SET_CONTEXT_VALUE` (`key`, scalar-or-null `value`); task handlers are selected from the server registry and do not evaluate user code. `APPROVAL` supports `assigneeStrategy: REQUESTER_MANAGER` or `ROLE`, with optional boolean `selfApprovalAllowed` (default false). Conditions are declarative objects with a dotted `path`, supported comparison `operator`, and scalar `value` except for `EXISTS`; arbitrary code is never evaluated. Priorities must be unique per source, and duplicate routes are rejected. Only draft versions may change; workflow/version locks serialize version numbering and publication. Invalid graph publication returns 400; concurrency conflicts return 409. Cross-tenant or missing workflow resources are hidden with 404.

### AI-generated draft endpoint

`POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/ai-drafts` uses the normal authenticated session and CSRF protections and requires `WORKFLOW_UPDATE`. The request body accepts a nonblank prompt (maximum 20,000 characters) and an optional tenant role code; unknown role codes are rejected before contacting the AI service. A successful response is the persisted `WorkflowVersionResponse` for a new `DRAFT` version, and the previous draft or published version is not overwritten. Generation never publishes, activates, archives, or executes a workflow.

Spring Boot sends the prompt and optional pre-authorized role code to `POST /internal/v1/workflows/generate` on FastAPI using `Authorization: Bearer <AI_SERVICE_SHARED_SECRET>` and `X-Correlation-ID`. Browser cookies, user session credentials, tenant IDs, workflow IDs, and database access are not sent to FastAPI. The Spring integration is configured with `AI_SERVICE_BASE_URL`, `AI_SERVICE_SHARED_SECRET`, `AI_SERVICE_CONNECT_TIMEOUT_MS` (default 2,000), `AI_SERVICE_READ_TIMEOUT_MS` (default 40,000), and `AI_SERVICE_MAX_RESPONSE_BYTES` (default 262,144); the service secret must be at least 32 characters and must not be a placeholder. Automatic retries are disabled. The provider call is outside a database transaction; Spring rechecks tenant authorization and workflow eligibility, then atomically creates the new version and saves its definition.

Spring strictly parses one bounded JSON definition, rejects duplicate keys, unknown fields, and trailing data, binds the existing definition DTO, and validates schema/configuration, role-code equality, transition graph, reachability, and termination before persistence. Only `MANUAL`, empty `definitionMetadata`, supported shallow input schema, supported node types, and scalar context-setting tasks are allowed. Role-based approvals can use only the role code Spring authorized for this request. Invalid output errors contain sanitized issue codes and paths, not model output or prompt text.

| Status | Meaning |
|---:|---|
| `401` / `403` | Existing session authentication or `WORKFLOW_UPDATE` authorization failure. |
| `404` | Workflow/tenant resource is missing or hidden across tenants; requested role code is not available in the tenant. |
| `409` | Workflow eligibility or version state changed before commit. |
| `429` | Configured Gemini provider rate limit or quota; no retry is attempted. |
| `502` | AI service/provider failure, malformed or unsupported candidate, or oversized response; details are sanitized. |
| `503` | Internal AI service configuration/authentication is unavailable. |
| `504` | Internal AI service request timed out. |

## Workflow Runtime APIs

All runtime routes require an authenticated session, an active tenant membership, the permission shown below, and CSRF protection for state-changing requests.

| Method and path | Permission | Behavior |
|---|---|---|
| `POST /api/v1/tenants/{tenantId}/workflow-instances` | `WORKFLOW_EXECUTE` | Requires `Idempotency-Key` (1–160 nonblank characters) and `{workflowId, inputData}`. Starts the current published version and pins its ID; returns 201 for a new instance and 200 for an identical replay. Reusing the key with a different workflow or input returns 409. Input is validated against the supported object-schema subset. |
| `GET /api/v1/tenants/{tenantId}/workflow-instances?status=&workflowId=&page=0&size=20` | `WORKFLOW_RUN_READ` | Tenant-scoped paginated instance summaries; page is non-negative and size is 1–100. |
| `GET /api/v1/tenants/{tenantId}/workflow-instances/status-counts` | `WORKFLOW_RUN_READ` | Returns counts for every workflow-instance status in the selected tenant, including zero-count statuses, using one grouped query. |
| `GET /api/v1/tenants/{tenantId}/workflow-instances/{instanceId}` | `WORKFLOW_RUN_READ` | Returns instance state plus input, current context, and output data. |
| `POST /api/v1/tenants/{tenantId}/workflow-instances/{instanceId}/cancel` | `WORKFLOW_RUN_CANCEL` | Cancels an active instance and pending approvals; returns the updated instance. Repeated or terminal cancellation returns 409. |
| `GET /api/v1/tenants/{tenantId}/approval-tasks?page=0&size=20` | `APPROVAL_TASK_READ` | Paginated pending inbox for tasks directly assigned to the caller's active membership or assigned to one of their tenant roles; size is 1–100. |
| `GET /api/v1/tenants/{tenantId}/approval-tasks/{taskId}` | `APPROVAL_TASK_READ` | Reads a task only when the caller's active membership matches its assignment. |
| `GET /api/v1/tenants/{tenantId}/approval-tasks/{taskId}/decisions` | `APPROVAL_TASK_READ` | Returns the task's decision history; caller must match the assignment. |
| `POST /api/v1/tenants/{tenantId}/approval-tasks/{taskId}/approve` or `/reject` | `APPROVAL_DECIDE` | Accepts optional `{comment}` (maximum 2,000 characters), records one decision, and returns the task. Approval resumes the workflow; rejection fails it. A duplicate/late decision returns 409. |

Approval role assignment is resolved within the workflow tenant; requester-manager assignment requires an active requester employee, active manager employee, and active manager membership. Decisions require both the relevant permission and assignment, and self-approval is denied unless explicitly enabled in the published workflow. Cancellation also cancels pending approval tasks and closes any active step attempt. Whitespace-only decision comments are stored as absent.

The runtime persists step executions and per-attempt results/statuses, but there is currently no API for reading step-execution or attempt history; the approval decision-history route is separate. `WORKFLOW_RUN_READ` grants access to the full input, context, and output values, so tenants must limit this permission when runs can contain sensitive data. Workflow execution and approval APIs are implemented; notifications, audit-event, and document APIs are not implemented.

Errors use centralized JSON structures. Validation failures return 400 with `VALIDATION_ERROR` and field errors; disabled registration returns 403 `REGISTRATION_DISABLED`; duplicate registration conflicts use a generic 409; invalid login returns generic 401 `INVALID_CREDENTIALS`; missing authentication returns 401 `UNAUTHORIZED`; denied method authorization returns structured 403.
