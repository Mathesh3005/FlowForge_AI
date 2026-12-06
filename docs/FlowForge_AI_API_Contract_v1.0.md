# FlowForge AI --- API Contract

**Version:** 1.0\
**Status:** Draft for implementation review\
**Date:** 05 December 2026\
**Related documents:** `docs/SRS.md`, `docs/TRD.md`,
`docs/Database-Design.md`

------------------------------------------------------------------------

## 1. Purpose

This document defines the initial REST API contract for the FlowForge AI
MVP. It establishes resource paths, HTTP methods, request and response
shapes, authorization expectations, validation rules, pagination, and
error semantics.

The contract is intentionally limited to the first complete vertical
slice: - Authentication and current-user context - Tenant membership and
employee directory - Workflow definition drafts and publication -
Workflow instance creation and execution status - Approval inbox and
approval decisions - Notifications and execution history

AI generation, document ingestion, RAG, and broker administration
endpoints are deferred until those features are implemented.

## 2. API Conventions

### 2.1 Base path and content type

-   Base path: `/api/v1`
-   Request/response format: `application/json`
-   Character encoding: UTF-8
-   Production transport: HTTPS only
-   Date/time format: ISO 8601 with timezone offset; responses use UTC
    (`Z`)
-   Resource identifiers: UUID strings
-   API versioning: URL version prefix (`/v1`)

### 2.2 HTTP semantics

  -----------------------------------------------------------------------
  Method                              Intended use
  ----------------------------------- -----------------------------------
  `GET`                               Read a resource or collection

  `POST`                              Create a resource or trigger an
                                      explicit command

  `PUT`                               Replace a resource representation
                                      when full replacement is intended

  `PATCH`                             Apply a partial update to a mutable
                                      resource

  `DELETE`                            Delete only where deletion is
                                      explicitly permitted
  -----------------------------------------------------------------------

Do not use `GET` requests to trigger workflow execution, approvals,
publication, or other side effects.

### 2.3 Common response envelope

Successful single-resource responses return the resource object directly
unless the endpoint is a command response. Collection endpoints return
the pagination envelope defined in Section 8.

Command response example:

``` json
{
  "data": {
    "workflowInstanceId": "9b3d0d36-7a88-4b3f-9f21-9f6b51b4b94a",
    "status": "PENDING"
  },
  "meta": {
    "correlationId": "7d1db1aa-0bb5-49e6-b7e0-f53a1aab2c12"
  }
}
```

### 2.4 Common error envelope

All API errors use a stable structure:

``` json
{
  "type": "https://api.flowforge.example/problems/validation-error",
  "title": "Validation failed",
  "status": 400,
  "code": "VALIDATION_ERROR",
  "detail": "One or more fields are invalid.",
  "instance": "/api/v1/workflows",
  "correlationId": "7d1db1aa-0bb5-49e6-b7e0-f53a1aab2c12",
  "fieldErrors": [
    {
      "field": "name",
      "code": "NOT_BLANK",
      "message": "Name must not be blank."
    }
  ]
}
```

Rules: - `code` is a stable machine-readable application error code. -
`detail` must not expose stack traces, SQL, internal hostnames, secrets,
or sensitive data. - `fieldErrors` is optional and used for request
validation. - `correlationId` must be returned for support and
diagnostics. - Do not return raw exception messages to clients.

## 3. Authentication and Request Security

### 3.1 Authentication strategy

The current backend uses session authentication for protected endpoints;
clients must retain the session cookie. State-changing requests also
require a CSRF token. Bearer authentication is not implemented.

``` http
Authorization: Bearer <access-token>
```

Any future authentication strategy change must update this contract and
the browser security model together.

### 3.2 Tenant context

For tenant-scoped endpoints, the active tenant is resolved from the
authenticated identity and an authorized active membership.

An optional header may select among memberships:

``` http
X-Tenant-Id: <tenant-uuid>
```

This header is a tenant-selection hint, not proof of authorization. The
backend must verify that the authenticated user has an active membership
in that tenant and the required permission. If the application uses a
single active tenant in the token/session, the header may be omitted.

Never trust a request-body `tenantId` to establish tenant access.

### 3.3 Authorization rules

-   Deny by default.
-   Enforce authorization in the backend service/domain layer.
-   UI route guards are usability controls, not security controls.
-   A workflow designer may create and edit drafts only with the
    corresponding permission.
-   Only an authorized publisher may publish a workflow version.
-   Only an assigned or otherwise policy-authorized approver may decide
    an approval.
-   Users may read only workflow instances and documents allowed by
    tenant and resource-level policy.
-   Auditors receive read-only access to the permitted audit scope.

## 4. Authentication Endpoints

### 4.1 Register a user

`POST /auth/register`

MVP registration may be invitation-only. If open registration is
disabled, return `403 REGISTRATION_DISABLED`.

Request:

``` json
{
  "displayName": "Arun Kumar",
  "email": "arun@example.com",
  "password": "Example-password-not-for-production"
}
```

Validation: - `displayName`: required, trimmed, 1--160 characters. -
`email`: required, valid format, normalized to lowercase. - `password`:
required; enforce the configured password policy. - Never log the
password.

Success: `201 Created`

``` json
{
  "userId": "e8db3d4e-6dc3-42a9-9cc0-9a0e5bfa3a10",
  "email": "arun@example.com",
  "status": "ACTIVE"
}
```

### 4.2 Login

`POST /auth/login`

Request:

``` json
{
  "email": "arun@example.com",
  "password": "Example-password-not-for-production"
}
```

Success: `200 OK`

The exact token response depends on the approved token strategy. If
bearer tokens are selected:

``` json
{
  "accessToken": "<opaque-or-signed-access-token>",
  "tokenType": "Bearer",
  "expiresIn": 900,
  "user": {
    "id": "e8db3d4e-6dc3-42a9-9cc0-9a0e5bfa3a10",
    "displayName": "Arun Kumar",
    "email": "arun@example.com"
  },
  "memberships": [
    {
      "tenantId": "c68d9d21-71e2-4f5c-9b82-0ad6d3a6b2a0",
      "tenantName": "Acme Ltd",
      "membershipId": "5ad08f1a-8d6c-4e55-bb3b-2ed17c7d6c20",
      "roles": ["EMPLOYEE"]
    }
  ]
}
```

Failure: - `401 INVALID_CREDENTIALS` for invalid credentials. - Use a
generic response that does not disclose whether the email exists. -
Apply rate limiting and security logging.

### 4.3 Logout

`POST /auth/logout`

Protected endpoint. Revoke the refresh token/session if supported. For
stateless access tokens, document the revocation strategy and short
token lifetime.

Success: `204 No Content`.

### 4.4 Current user

`GET /auth/me`

Success: `200 OK`

``` json
{
  "id": "e8db3d4e-6dc3-42a9-9cc0-9a0e5bfa3a10",
  "displayName": "Arun Kumar",
  "email": "arun@example.com",
  "memberships": [
    {
      "tenantId": "c68d9d21-71e2-4f5c-9b82-0ad6d3a6b2a0",
      "tenantName": "Acme Ltd",
      "membershipId": "5ad08f1a-8d6c-4e55-bb3b-2ed17c7d6c20",
      "status": "ACTIVE",
      "roles": ["EMPLOYEE"],
      "permissions": ["workflow.instance.create", "workflow.instance.read.own"]
    }
  ]
}
```

Do not return password hashes, token secrets, or internal security
metadata.

## 5. Tenant and Employee Endpoints

### 5.1 List current user's tenant memberships

`GET /tenants/mine`

Returns only memberships belonging to the authenticated user.

Success: `200 OK`

``` json
{
  "items": [
    {
      "tenantId": "c68d9d21-71e2-4f5c-9b82-0ad6d3a6b2a0",
      "name": "Acme Ltd",
      "membershipId": "5ad08f1a-8d6c-4e55-bb3b-2ed17c7d6c20",
      "status": "ACTIVE",
      "roles": ["EMPLOYEE"]
    }
  ]
}
```

### 5.2 List employees

`GET /employees?page=0&size=20&sort=displayName,asc`

Permission: `employee.read`.

Supported filters: - `department` - `employmentStatus` - `search`
(bounded search across approved fields)

Do not allow arbitrary database column names in `sort`.

Success: paginated response (Section 8).

### 5.3 Get employee

`GET /employees/{employeeId}`

Permission: `employee.read` or the employee's own profile permission.

Return only fields the caller is allowed to view.

### 5.4 Create employee profile

`POST /employees`

Permission: `employee.create`.

Request:

``` json
{
  "membershipId": "5ad08f1a-8d6c-4e55-bb3b-2ed17c7d6c20",
  "employeeNumber": "EMP-1042",
  "department": "Engineering",
  "jobTitle": "Software Engineer",
  "managerEmployeeId": "8fbd35ad-6d6a-40d8-97f2-00d1b51b8f30",
  "employmentStatus": "ACTIVE",
  "startDate": "2026-07-01"
}
```

Success: `201 Created`.

The backend must verify that the membership and manager belong to the
active tenant.

### 5.5 Update employee profile

`PATCH /employees/{employeeId}`

Permission: `employee.update`.

Only explicitly mutable fields may be changed. The tenant ID and
membership ownership are immutable through this endpoint.

## 6. Workflow Definition Endpoints

The implemented tenant-scoped base path is
`/api/v1/tenants/{tenantId}/workflows`. All routes require an authenticated
session, an active tenant membership, and the permission shown below.
Missing or cross-tenant resources return `404`; missing permissions return
`403`. Unsafe methods require CSRF protection.

### 6.1 List workflows

`GET /api/v1/tenants/{tenantId}/workflows?search=&status=DRAFT&page=0&size=20&sort=updatedAt&direction=desc`

Permission: `WORKFLOW_READ`.

Supported filters are `search` and `status` (`DRAFT`, `PUBLISHED`, or
`ARCHIVED`). Search is limited to 100 characters; page size is 1–100.
Sort fields are `name`, `status`, `createdAt`, and `updatedAt`; direction
must be `asc` or `desc`.

Success: paginated workflow summaries.

### 6.2 Create workflow draft

`POST /api/v1/tenants/{tenantId}/workflows`

Permission: `WORKFLOW_CREATE`.

Request:

``` json
{
  "name": "Employee Leave Approval",
  "description": "Request and approve employee leave.",
  "triggerType": "MANUAL"
}
```

Only `MANUAL` triggers are supported. Creation returns `201 Created` and
also creates the initial empty `DRAFT` version (version number 1).

``` json
{
  "id": "c34d0d20-c1ad-4d13-80e5-3b1b3edc2a10",
  "name": "Employee Leave Approval",
  "description": "Request and approve employee leave.",
  "status": "DRAFT",
  "latestVersionNumber": 1,
  "createdAt": "2026-12-05T08:00:00Z"
}
```

### 6.3 Get workflow definition

`GET /api/v1/tenants/{tenantId}/workflows/{workflowId}`

Permission: `WORKFLOW_READ`.

Returns workflow metadata and version summaries. It must not return
another tenant's workflow.

### Workflow metadata and lifecycle

`PUT /api/v1/tenants/{tenantId}/workflows/{workflowId}` updates `name` and
`description` and returns `200 OK`. Permission: `WORKFLOW_UPDATE`. Archived
workflows must be activated before metadata or versions can be edited.

`POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/activate` returns
`200 OK` and requires an existing published version. `POST
/api/v1/tenants/{tenantId}/workflows/{workflowId}/archive` returns `200 OK`.
Both require `WORKFLOW_UPDATE`.

### 6.4 Create a new draft version

`POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions`

Permission: `WORKFLOW_UPDATE`.

Request:

``` json
{
  "sourceVersionId": "7b0d7e2e-c24f-4d2c-bf6c-7f34bde1a002"
}
```

`sourceVersionId` is optional. If omitted, create an empty draft with a
`MANUAL` trigger and an object input schema. If supplied, copy the selected
version's definition into a new draft. Version numbers are unique and
allocated under a workflow lock. Published version contents are immutable.

Success: `201 Created`.

### 6.5 Get workflow version

`GET /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}`

Permission: `WORKFLOW_READ`.

Returns: - Version metadata - Input schema - Step definitions -
Transitions - Publication information

### 6.6 Save workflow version configuration

`PUT /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/definition`

Permission: `WORKFLOW_UPDATE`.

Request:

``` json
{
  "triggerType": "MANUAL",
  "inputSchema": {
    "type": "object"
  },
  "steps": [
    {
      "stepKey": "start",
      "name": "Start",
      "type": "START",
      "configuration": {}
    },
    {
      "stepKey": "manager-approval",
      "name": "Manager Approval",
      "type": "APPROVAL",
      "configuration": {
        "assigneeStrategy": "REQUESTER_MANAGER",
        "selfApprovalAllowed": false
      }
    },
    {
      "stepKey": "end",
      "name": "End",
      "type": "END",
      "configuration": {}
    }
  ],
  "transitions": [
    {
      "sourceStepKey": "start",
      "targetStepKey": "manager-approval"
    },
    {
      "sourceStepKey": "manager-approval",
      "targetStepKey": "end",
      "condition": {
        "path": "approval.decision",
        "operator": "EQUALS",
        "value": "APPROVED"
      }
    }
  ]
}
```

Rules: only draft versions may be edited; updates replace the complete
version definition. `inputSchema` must be a JSON object; deeper JSON Schema
validation is not implemented. Step and transition arrays are limited to
500 and 1,000 items respectively. Validation and publication enforce the
graph and configuration rules described in section 6.10. Arbitrary code,
SQL, shell commands, and executable expressions are not accepted.

Success: `200 OK` with validated version representation.

### 6.7 Validate workflow version

`POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/validation`

Permission: `WORKFLOW_READ`.

Success:

``` json
{
  "valid": false,
  "issues": [
    {
      "code": "GRAPH_CYCLE",
      "path": "transitions",
      "message": "Workflow graphs must be acyclic."
    }
  ]
}
```

Validation returns `200 OK` with `valid` and an `issues` array. Validation
is deterministic and performed by backend code.

### 6.8 Publish workflow version

`POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/publish`

Permission: `WORKFLOW_PUBLISH`. No request body is required.

Success: `200 OK`

``` json
{
  "workflowId": "c34d0d20-c1ad-4d13-80e5-3b1b3edc2a10",
  "versionId": "7b0d7e2e-c24f-4d2c-bf6c-7f34bde1a002",
  "versionNumber": 1,
  "status": "PUBLISHED",
  "publishedAt": "2026-12-05T08:30:00Z"
}
```

Publication revalidates the definition, records the publishing actor, and
updates the current published version pointer transactionally. Published
version contents are immutable. Workflow/version row locks serialize
publication; a competing publication that cannot proceed returns `409`.

### 6.9 Version history and retirement

`GET /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions` returns
version summaries newest first (`WORKFLOW_READ`).
`POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/retire`
retires a published version and returns `200 OK` (`WORKFLOW_PUBLISH`).
Version statuses are `DRAFT`, `PUBLISHED`, and `RETIRED`.

### 6.10 Graph and transition rules

Supported step types are `START`, `TASK`, `CONDITION`, `APPROVAL`, and
`END`. A valid graph has exactly one `START`, at least one `END`, no
incoming transition to `START`, no outgoing transition from `END`, and all
steps reachable from `START`. Duplicate step keys, missing endpoints,
self-loops, unreachable steps, and all cycles are rejected; workflow
graphs are DAG-only. A `CONDITION` step requires at least one conditional
outgoing transition.

`START`, `TASK`, `CONDITION`, and `END` configurations must be empty.
`APPROVAL` requires `assigneeStrategy: REQUESTER_MANAGER` and may include
boolean `selfApprovalAllowed`. Other fields/configurations are rejected.

A transition condition is either `null` (unconditional) or an object with
`path` and `operator`; dot-separated property paths and operators
`EQUALS`, `NOT_EQUALS`, `GREATER_THAN`, `GREATER_THAN_OR_EQUAL`,
`LESS_THAN`, `LESS_THAN_OR_EQUAL`, `CONTAINS`, and `EXISTS` are supported.
`EXISTS` takes only `path` and `operator`; other operators also require a
string, number, or boolean `value`. Conditions do not execute code.
Transition priorities must be unique per source step, and duplicate
source/target/condition routes are rejected.

Transitions are edited only in draft versions. Create with
`POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/transitions`
(`WORKFLOW_UPDATE`, `201 Created`); update with `PUT` on the same path
plus `/{transitionId}` (`200 OK`); delete with `DELETE` on that item path
(`204 No Content`). Requests use `sourceStepId`, `targetStepId`, optional
`condition`, and `priority`; both step IDs must belong to the same
workflow version. Invalid conditions/endpoints return `400`; duplicate
routes and priority conflicts return `409`.

The workflow definition/versioning APIs do not execute workflow instances;
instance execution and AI/LLM behavior remain out of scope.

## 7. Workflow Instance Endpoints

### 7.1 Start workflow instance

`POST /workflow-instances`

Permission: `workflow.instance.create`.

Headers:

``` http
Idempotency-Key: <client-generated-unique-key>
```

Request:

``` json
{
  "workflowVersionId": "7b0d7e2e-c24f-4d2c-bf6c-7f34bde1a002",
  "input": {
    "startDate": "2026-12-10",
    "endDate": "2026-12-12",
    "reason": "Personal leave"
  }
}
```

Success: `202 Accepted` if execution is scheduled asynchronously;
`201 Created` if the instance is created synchronously and no
asynchronous acceptance semantics are used. Select one behavior and keep
it consistent.

Response:

``` json
{
  "id": "9b3d0d36-7a88-4b3f-9f21-9f6b51b4b94a",
  "workflowVersionId": "7b0d7e2e-c24f-4d2c-bf6c-7f34bde1a002",
  "status": "PENDING",
  "requestedAt": "2026-12-05T08:45:00Z",
  "correlationId": "7d1db1aa-0bb5-49e6-b7e0-f53a1aab2c12"
}
```

Rules: - The version must be published and belong to the active
tenant. - Validate input against the version's input schema. - The
backend derives requester identity from authentication. - The backend
ignores or rejects client-supplied tenant and requester IDs. - Enforce
idempotency for repeated requests using the same key and request
scope. - Do not start an unpublished draft.

### 7.2 List workflow instances

`GET /workflow-instances?page=0&size=20&status=RUNNING`

Permission depends on the caller's scope: own runs, department runs, or
tenant-wide runs.

Supported filters: - `status` - `workflowDefinitionId` - `requestedBy` -
`createdAfter` - `createdBefore`

Success: paginated response.

### 7.3 Get workflow instance

`GET /workflow-instances/{instanceId}`

Returns instance metadata, status, requester summary, workflow version,
and permitted input/output summaries.

### 7.4 Get execution steps

`GET /workflow-instances/{instanceId}/steps`

Returns step execution status, attempt count, timing, and safe error
summaries. Do not expose internal stack traces or secrets.

### 7.5 Get step attempt history

`GET /workflow-instances/{instanceId}/steps/{stepExecutionId}/attempts`

Permission: same resource-level permission as viewing the run.

Returns chronological attempt records, including sanitized error codes
and timestamps.

### 7.6 Cancel workflow instance

`POST /workflow-instances/{instanceId}/cancel`

Permission: `workflow.instance.cancel` and resource-level policy.

Request:

``` json
{
  "reason": "Requester cancelled the leave request."
}
```

Cancellation is a domain command, not a generic status update. The
backend verifies that the instance is cancellable and records actor and
reason.

## 8. Approval Endpoints

### 8.1 List approval inbox

`GET /approvals/inbox?page=0&size=20&status=PENDING`

Permission: `approval.read.assigned` or a broader authorized approval
permission.

The backend resolves assignments and returns only tasks the caller is
allowed to act on or inspect.

### 8.2 Get approval task

`GET /approvals/{approvalTaskId}`

Returns: - Approval task status and due date - Workflow instance
summary - Requester summary - Approval context required for the
decision - Available actions allowed for the caller

Do not expose unrelated employee or tenant data.

### 8.3 Submit approval decision

`POST /approvals/{approvalTaskId}/decision`

Permission: `approval.decide`.

Request:

``` json
{
  "decision": "APPROVED",
  "comment": "Approved based on available leave balance."
}
```

Success: `200 OK`

``` json
{
  "approvalTaskId": "40c1d8f3-2a35-4a22-8b34-0e9d5bbddc20",
  "status": "APPROVED",
  "decision": {
    "id": "d2ed6c9e-0d4b-4e29-a2d0-21a1c6ad56a7",
    "decision": "APPROVED",
    "decidedAt": "2026-12-05T09:15:00Z"
  }
}
```

Rules: - Only `APPROVED` or `REJECTED` are valid decisions. - Task must
still be pending. - Verify current tenant, membership status,
assignment, role permission, and workflow policy. - Enforce
self-approval restrictions. - Use a transaction and concurrency control
so only one final decision succeeds. - Do not permit a client to set the
task or workflow instance status directly.

## 9. Notifications and Audit Endpoints

### 9.1 List notifications

`GET /notifications?page=0&size=20&unreadOnly=true`

Returns only notifications for the authenticated membership in the
active tenant.

### 9.2 Mark notification as read

`PATCH /notifications/{notificationId}/read`

Success: `204 No Content`.

The notification must belong to the authenticated recipient and active
tenant.

### 9.3 List audit events

`GET /audit-events?page=0&size=50&resourceType=WORKFLOW_INSTANCE&resourceId={uuid}`

Permission: `audit.read`.

Audit access is read-only and must be tenant-scoped. Restrict filters
and response fields to avoid sensitive-data disclosure.

## 10. Pagination, Filtering, and Sorting

Use zero-based pagination.

Request example:

``` http
GET /api/v1/workflows?page=0&size=20&sort=updatedAt,desc
```

Rules: - Default `page`: `0`. - Default `size`: `20`. - Maximum `size`:
`100`. - Sort fields must be allowlisted per endpoint. - Invalid page,
size, or sort values return `400 VALIDATION_ERROR`.

Response:

``` json
{
  "items": [],
  "page": 0,
  "size": 20,
  "totalElements": 0,
  "totalPages": 0,
  "first": true,
  "last": true
}
```

Use cursor pagination later if audit/event volumes make offset
pagination inefficient.

## 11. Standard HTTP Status Codes

  -----------------------------------------------------------------------
  Status                  Meaning                 Typical use
  ----------------------- ----------------------- -----------------------
  `200`                   OK                      Successful read,
                                                  update, or command

  `201`                   Created                 Resource created

  `202`                   Accepted                Work accepted for
                                                  asynchronous processing

  `204`                   No Content              Successful operation
                                                  with no response body

  `400`                   Bad Request             Invalid JSON,
                                                  validation failure,
                                                  invalid filter

  `401`                   Unauthorized            Missing or invalid
                                                  authentication

  `403`                   Forbidden               Authenticated but not
                                                  authorized

  `404`                   Not Found               Resource absent or
                                                  deliberately concealed
                                                  due to access policy

  `409`                   Conflict                State conflict,
                                                  duplicate decision,
                                                  version conflict

  `413`                   Payload Too Large       Request or upload
                                                  exceeds limit

  `415`                   Unsupported Media Type  Unsupported content
                                                  type

  `422`                   Unprocessable Content   Well-formed request
                                                  violates a domain rule,
                                                  if adopted consistently

  `429`                   Too Many Requests       Rate limit exceeded

  `500`                   Internal Server Error   Unexpected server
                                                  failure

  `503`                   Service Unavailable     Required dependency
                                                  unavailable
  -----------------------------------------------------------------------

Choose a consistent policy between `400` and `422` for domain
validation. Do not vary it arbitrarily between controllers.

## 12. Error Code Catalogue

  ----------------------------------------------------------------------------------
  Code                                                    HTTP Meaning
  ------------------------------- ---------------------------- ---------------------
  `VALIDATION_ERROR`                                       400 Request field or
                                                               schema invalid

  `INVALID_CREDENTIALS`                                    401 Login failed

  `TOKEN_EXPIRED`                                          401 Access token expired

  `ACCESS_DENIED`                                          403 Permission missing

  `TENANT_ACCESS_DENIED`                                   403 No active
                                                               membership/access to
                                                               tenant

  `RESOURCE_NOT_FOUND`                                     404 Resource unavailable

  `REGISTRATION_DISABLED`                                  403 Registration is not
                                                               enabled

  `EMAIL_ALREADY_EXISTS`                                   409 Global email already
                                                               registered

  `EMPLOYEE_NUMBER_CONFLICT`                               409 Employee number
                                                               already used in
                                                               tenant

  `VERSION_NOT_EDITABLE`                                    409 Only draft versions
                                                               can be edited

  `WORKFLOW_VALIDATION_FAILED`                             400 Version cannot be
                                                               published

  `WORKFLOW_NOT_PUBLISHED`                                 409 Attempt to start a
                                                               non-published version

  `IDEMPOTENCY_KEY_REUSED`                                 409 Same key reused with
                                                               a different request
                                                               payload

  `INVALID_WORKFLOW_TRANSITION`                            409 Requested state
                                                               transition is not
                                                               permitted

  `APPROVAL_ALREADY_DECIDED`                               409 Approval task is no
                                                               longer pending

  `SELF_APPROVAL_NOT_ALLOWED`                              403 Requester attempted
                                                               prohibited
                                                               self-approval

  `RATE_LIMIT_EXCEEDED`                                    429 Caller exceeded
                                                               configured rate

  `DEPENDENCY_UNAVAILABLE`                                 503 Required service is
                                                               temporarily
                                                               unavailable
  ----------------------------------------------------------------------------------

Error codes are part of the public contract. Once released, do not
change their meaning without API versioning or a documented
compatibility plan.

## 13. Concurrency and Idempotency

### 13.1 Workflow draft and publication concurrency

Draft endpoints do not currently expose `ETag`/`If-Match`; concurrent
draft updates are serialized but remain last-write-wins. Publication and
version-number allocation use workflow row locks and database uniqueness
constraints to prevent conflicting published/current-version state.
Adding stale-draft detection requires a separately versioned API change.

### 13.2 Idempotency

Use `Idempotency-Key` for operations that create workflow instances or
may trigger consequential side effects.

-   Scope key by tenant, actor, and operation.
-   Store a request fingerprint and resulting resource reference.
-   Same key + same payload returns the original outcome.
-   Same key + different payload returns `409 IDEMPOTENCY_KEY_REUSED`.
-   Define a retention period for idempotency records.

Approval decisions must additionally be protected by pending-state
checks and database concurrency control.

## 14. API Security and Data Validation Requirements

-   Validate request DTOs with explicit constraints.
-   Validate workflow JSON schemas and step-specific configuration on
    the server.
-   Apply request body size limits.
-   Normalize email addresses consistently.
-   Use parameterized database access; never concatenate client input
    into SQL.
-   Allowlist filter and sort fields.
-   Apply rate limits to login, registration, workflow creation, AI
    endpoints, and expensive queries.
-   Enforce tenant and resource-level authorization on every request.
-   Return generic errors for unauthorized resource discovery where
    appropriate.
-   Redact personal and confidential data from logs.
-   Use CORS allowlists for known frontend origins.
-   Require CSRF protection if browser authentication uses cookies.
-   Never accept arbitrary code as workflow expressions or AI tool
    arguments.

## 15. OpenAPI Implementation Requirements

The implementation must publish an OpenAPI 3.x document for `/api/v1`.

OpenAPI should define: - All paths and HTTP methods. - Authentication
schemes. - Request and response schemas. - Required/optional fields and
validation constraints. - Enumerations for statuses and decisions. -
Standard error response schema. - Pagination parameters. - Examples for
common success and failure cases.

Keep DTOs separate from persistence entities. Changes to database entity
fields must not automatically change the public API contract.

## 16. MVP Endpoint Implementation Order

  --------------------------------------------------------------------------
                         Order Endpoint group          Completion criteria
  ---------------------------- ----------------------- ---------------------
                             1 `/auth`                 Login and
                                                       current-user context
                                                       work securely

                             2 `/tenants/mine`,        Membership and
                               `/employees`            employee scope are
                                                       tenant-safe

                             3 `/workflows` and        Draft creation, edit,
                               `/versions`             validation, and
                                                       publication work

                             4 `/workflow-instances`   Published workflow
                                                       can be started and
                                                       inspected

                             5 `/approvals`            Assigned approver can
                                                       approve/reject
                                                       exactly once

                             6 `/notifications`,       User can see updates
                               `/audit-events`         and authorized audit
                                                       history

                             7 OpenAPI + integration   Contract is
                               tests                   documented and tested
  --------------------------------------------------------------------------

## 17. Required API Integration Tests

At minimum, verify:

1.  Unauthenticated requests to protected endpoints return `401`.
2.  Authenticated users without permission receive `403`.
3.  Tenant A users cannot read, update, publish, execute, or approve
    Tenant B resources.
4.  A draft workflow cannot be started.
5.  A published workflow version cannot be edited.
6.  Invalid step configuration prevents publication.
7.  Starting a workflow with invalid input is rejected.
8.  Repeating a start request with the same idempotency key does not
    create a duplicate instance.
9.  Reusing an idempotency key with a different payload returns a
    conflict.
10. Two concurrent approval decisions cannot both succeed.
11. An unauthorized user cannot mark another user's notification as
    read.
12. API errors do not disclose SQL, stack traces, secrets, or sensitive
    payloads.
13. Pagination limits and sort allowlists are enforced.
14. All state-changing operations produce required audit records.

## 18. Contract Readiness

Workflow definition, versioning, validation, transition, permission, and
publication-concurrency behavior are implemented. Workflow instance
execution and approval assignment/manager resolution are also implemented;
see `api/API-DOCUMENTATION.md` for the actual routes and current behavior.
This contract remains a design reference and includes planned behavior that
is not implemented, including notification and audit integrations. The
current session/CSRF authentication model is documented in section 3. The
current audit verification status and limitations are tracked in
`testing/TEST-RESULTS.md`; implementation does not imply production
readiness.
