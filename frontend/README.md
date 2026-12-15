# FlowForge AI frontend

The frontend is a React 18 + TypeScript single-page application built with Vite
and Tailwind CSS. Its source is organized by application bootstrapping,
shared UI, layout, pages, API access, and global styles under `src/`.

## Local development

```powershell
npm install
npm run dev
```

The default API base is `/api/v1`. Vite proxies `/api` to
`http://localhost:8080` during development, matching the Spring Boot
`server.port` default. Override `VITE_API_PROXY_TARGET` when the backend runs at
a different local address, or set `VITE_API_BASE_URL` when the frontend should
call a different API origin/prefix. Deployments should use a same-origin reverse
proxy or a backend CORS policy that allows credentialed requests.

## Application structure

- `src/app/` wires React Router, TanStack Query, and session-based auth guards.
- `src/lib/` contains the shared Axios client and tenant-scoped auth, dashboard,
  workflow, execution, approval, employee, and membership API calls.
- `src/layout/` contains the responsive sidebar, header, and route outlet.
- `src/components/ui/` contains reusable controls, table, dialog, badge, and
  loading/error/empty states.
- `src/pages/` contains the authentication, dashboard, workflow, execution,
  approval, employee, settings, and not-found pages.
- `src/styles/` defines the global type, color, radius, shadow, and motion tokens.

## Authentication contract

The frontend follows the implemented Spring Boot API. Requests use the
`/api/v1` base path; no bearer tokens are used or stored in browser storage.

| Method and path | Request and response |
|---|---|
| `GET /api/v1/auth/csrf` | Public. Returns `{ "headerName": string, "token": string }`; the frontend sends the returned token using the returned header name on unsafe requests. |
| `POST /api/v1/auth/login` | `{ "email": string, "password": string }`; returns the current-user DTO and creates a server session. |
| `GET /api/v1/auth/me` | Authenticated. Returns the current-user DTO; `401 UNAUTHORIZED` means there is no active session. |
| `POST /api/v1/auth/logout` | Authenticated + CSRF. Returns `204` and invalidates the server session. |
| `POST /api/v1/auth/register` | Public + CSRF. `{ "displayName": string, "email": string, "password": string }`; returns `201` with `{ "userId": string, "email": string, "status": string }`. Registration is disabled unless `FLOWFORGE_REGISTRATION_ENABLED=true`. Registration does not create a login session. |

The current-user DTO contains `id`, `displayName`, `email`, and `memberships`.
Each membership has `tenantId`, `tenantName`, `membershipId`, `status`,
`roles`, and `permissions`. The session cookie is HTTP-only and SameSite=Lax;
the browser sends it through Axios `withCredentials`. CSRF header names are
read from the server response, not hardcoded.

Backend errors use `{ status, code, detail, instance, correlationId,
fieldErrors }`; each field error has `field`, `code`, and `message`. The UI
shows field errors for validation responses, gives a generic invalid-credentials
message for `401`, handles disabled registration and CSRF `403` responses,
uses a generic conflict message for `409`, and does not display server details
for `5xx` responses. A `401` from a session check or later API request clears
the cached user and returns protected routes to sign-in.

Login validation follows the backend's nonblank email/password and email
constraints. Registration additionally validates the 160-character display
name limit, 12-character password minimum, and 72-byte UTF-8 password limit.
Other pages intentionally contain no mock records and do not call undocumented
API endpoints.

## Dashboard data

The dashboard uses the selected active membership's tenant ID and checks its
`WORKFLOW_READ`, `WORKFLOW_RUN_READ`, and `APPROVAL_TASK_READ` permissions
before querying the matching tenant-scoped endpoints. Backend authorization
remains authoritative; 403 responses are shown as access errors and 401
responses follow the shared session-expiration flow.

| Dashboard data | Implemented API source |
|---|---|
| Total workflows and recent workflow activity | `GET /api/v1/tenants/{tenantId}/workflows`; the total comes from `totalElements`, and recent items are sorted by `updatedAt` descending. |
| Active workflows | The same workflow endpoint filtered to `status=PUBLISHED`; displayed as published definitions because that is the supported active-like status. |
| Running/failed execution metrics and status distribution | `GET /api/v1/tenants/{tenantId}/workflow-instances`; the dashboard reads `totalElements` for each backend-supported execution status and displays recent instances from the unfiltered page. |
| Pending approvals | `GET /api/v1/tenants/{tenantId}/approval-tasks`; this is the authenticated member's pending inbox, counted from `totalElements`. |

The backend has no combined dashboard aggregation or activity-feed endpoint.
Execution status counts use the dedicated tenant-scoped
`GET /api/v1/tenants/{tenantId}/workflow-instances/status-counts` endpoint;
recent activity is assembled from workflow updates and workflow-instance
creation timestamps, and execution entries link to the existing executions
route. The Create workflow action opens Workflows, where workflow creation is
implemented. The Workflow designer navigation route is a landing page; open a
draft from its workflow details to enter the visual editor.

## Workflow management

The workflow list and detail pages use the tenant-scoped Spring Boot workflow
API through the shared Axios client. The active tenant comes from the
authenticated membership context; tenant IDs and credentials are not persisted
or hardcoded. Unsafe requests use the API client's CSRF handling, and query
cache entries are scoped by tenant.

| Method and path | Permission | Frontend behavior |
|---|---|---|
| `GET /api/v1/tenants/{tenantId}/workflows` | `WORKFLOW_READ` | Tenant workflow list, supported `search`, `status`, `page`, `size`, `sort`, and `direction` query parameters. |
| `POST /api/v1/tenants/{tenantId}/workflows` | `WORKFLOW_CREATE` | Creates workflow metadata with `name`, nullable `description`, and `triggerType: "MANUAL"`; backend creates the initial empty draft. |
| `GET /api/v1/tenants/{tenantId}/workflows/{workflowId}` | `WORKFLOW_READ` | Loads metadata and version summaries. |
| `PUT /api/v1/tenants/{tenantId}/workflows/{workflowId}` | `WORKFLOW_UPDATE` | Updates workflow name and description. |
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions` | `WORKFLOW_UPDATE` | Creates a draft, optionally copied from a selected source version. |
| `GET /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}` | `WORKFLOW_READ` | Loads version metadata, input schema, steps, and transitions. |
| `PUT /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/definition` | `WORKFLOW_UPDATE` | Saves the JSON-edited trigger, schema, metadata, steps, and transitions for a draft. |
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/validation` | `WORKFLOW_READ` | Runs backend graph/configuration validation and displays its issues. |
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/publish` | `WORKFLOW_PUBLISH` | Validates and publishes a draft after user confirmation. |
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/versions/{versionId}/retire` | `WORKFLOW_PUBLISH` | Retires a published version after user confirmation. |
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/activate` | `WORKFLOW_UPDATE` | Reactivates an archived workflow when a published version exists. |

List pagination uses the backend `PageResponse` fields (`content`, `page`,
`size`, `totalElements`, `totalPages`). Search is limited to 100 characters;
page size is 1–100; supported sort fields are `name`, `status`, `createdAt`,
and `updatedAt`, with ascending or descending direction. Creation requires a
nonblank name up to 180 characters, description up to 4,000 characters, and
the only currently supported trigger is `MANUAL`.

Only draft versions of non-archived workflows can be edited. Published and
retired definitions are immutable. Publish and retire actions are shown only
with `WORKFLOW_PUBLISH`; metadata and draft edits require `WORKFLOW_UPDATE`.
Permission checks improve the UI experience, while backend authorization
remains authoritative. API errors are sanitized; field validation errors are
shown on forms, and 401/403 responses are handled without exposing internal
server details.

The visual editor is implemented with `@xyflow/react` at
`/workflows/:workflowId/versions/:versionId/designer`. It loads a draft through
the version detail API, maps step positions and transitions to canvas nodes and
edges, and saves the complete definition with the documented `PUT .../definition`
contract. It supports the backend's `START`, `TASK`, `CONDITION`, `APPROVAL`,
and `END` types; task context values use the supported SET_CONTEXT_VALUE shape,
approval settings use the supported strategies, and condition routes use the
documented path/operator/scalar-value structure. Only CONDITION steps can have
multiple outgoing routes; no parallel execution or arbitrary scripts are
implemented.

The editor uses backend validation (`POST .../validation`) and displays the
returned issue paths and messages. Publishing is permission-gated, requires a
clean saved draft, confirms the action, runs server validation, and then calls
the atomic publish endpoint, which validates again. The existing JSON editor
remains available from workflow details as an alternate editing surface. The
backend also supports archiving workflows, but the workflow management UI does
not currently expose an archive action; this is a UI scope limitation, not a
missing backend endpoint.

## Execution monitoring

The execution list and details pages use the verified tenant-scoped workflow
instance endpoints. Both pages select an active membership and require
`WORKFLOW_RUN_READ` before requesting execution data. The list identifies each
workflow using the backend-provided workflow ID; a workflow link is shown only
when the membership also has `WORKFLOW_READ`.

| Method and path | Permission | Frontend behavior |
|---|---|---|
| `GET /api/v1/tenants/{tenantId}/workflow-instances?page=&size=&status=&workflowId=` | `WORKFLOW_RUN_READ` | Loads newest-first paginated history. The UI supports the backend's status and exact workflow ID filters; it does not offer unsupported free-text search or sorting. |
| `GET /api/v1/tenants/{tenantId}/workflow-instances/{instanceId}` | `WORKFLOW_RUN_READ` | Loads instance status, workflow/version IDs, requester membership, correlation ID, timestamps, and input/context/output data. |
| `POST /api/v1/tenants/{tenantId}/workflow-instances/{instanceId}/cancel` | `WORKFLOW_RUN_CANCEL` | Confirms and cancels only `PENDING`, `RUNNING`, or `WAITING_FOR_APPROVAL` instances; the shared Axios client supplies session cookies and CSRF protection. Successful cancellation refreshes the detail, list, and status counts. |

The status overview reads backend `totalElements` counts for each supported
execution status. The detail page shows lifecycle timestamps and persisted
step/attempt evidence from `GET
/api/v1/tenants/{tenantId}/workflow-instances/{instanceId}/steps`; it does not
fabricate missing step durations or status-transition events. Failed executions
also support an evidence-based AI explanation through
`POST .../{instanceId}/ai-failure-explanation`. The explanation is informational
and does not retry or modify a workflow. Raw input, context, and output
payloads are not rendered. API errors are shown with sanitized messages.

## Routes

| Route | Page |
|---|---|
| `/` | Dashboard |
| `/workflows` | Workflows |
| `/workflows/:workflowId` | Workflow details and version management |
| `/workflows/:workflowId/versions/:versionId/designer` | Visual draft designer |
| `/workflow-designer` | Workflow designer |
| `/executions` | Execution history and status overview |
| `/executions/:instanceId` | Execution details |
| `/approvals` | Pending approval inbox |
| `/approvals/:taskId` | Approval details and decision history |
| `/employees` | Employees |
| `/settings` | Settings |
| `/login` | Session sign-in |
| `/register` | Registration (available when enabled by the backend) |
| `*` | Not found |

All workspace routes require an authenticated session. The frontend guard is a
navigation aid; backend authorization remains authoritative.

## Quality checks

```powershell
npm run lint
npm run typecheck
npm test
npm run build
```

Authentication integration tests exercise the documented request/response
shapes, CSRF header handling, session restoration/expiry, route guards,
registration policy, logout, and sanitized API errors.
Dashboard tests cover loading, live metric derivation, empty data, sanitized
API and permission errors, tenant selection, permission gating, and responsive
grid classes.
Workflow management tests cover tenant list pagination, search/status
parameters, creation and field errors, details/version loading, draft editing,
immutable published definitions, validation-before-publish, retirement
confirmation, permission gating, and empty/error states.
Workflow graph tests cover draft deserialization, supported node creation,
connection rules, node deletion, property updates, transition conditions, and
serialization to the backend definition shape.
Execution monitoring tests cover tenant-scoped history, pagination and
supported filters, status counts, empty/error/permission states, detail data,
persisted step/attempt evidence, AI explanation handling, and permission-gated
cancellation.

## Employees and settings

The employee directory uses the existing tenant-scoped employee API. Listing
supports backend `search`, exact `department`, `status`, `page`, `size`, `sort`,
and `direction` parameters; search is limited to 100 characters, page size to
100, and sort fields to `employeeNumber`, `department`, `jobTitle`,
`employmentStatus`, `startDate`, and `createdAt`. Create, edit, and employment
status changes use the `EMPLOYEE_CREATE`, `EMPLOYEE_UPDATE`, and
`EMPLOYEE_STATUS_MANAGE` permissions respectively. Creating an employee links
an existing membership by ID. Membership name, email, status, and roles are
queried only when `MEMBERSHIP_READ` is present; otherwise the page displays only
employee data and details already available in the authenticated user's own
membership summary.

Settings displays the current-user identity and membership summaries returned
by `/auth/me`, plus the existing dark/light theme preference. Theme preference
is the only setting persisted by this page (`flowforge-theme`); profile,
security, and notification editing are not supported.

Employee/settings tests cover tenant scoping, supported filters and pagination,
create/edit/status requests, permission-gated actions and membership
enrichment, empty/error states, and read-only account/theme display.

## Approval inbox

The approval inbox uses the active membership's tenant and requires
`APPROVAL_TASK_READ` before requesting tasks or decision history. The backend
returns only pending tasks assigned directly to the membership or to one of its
tenant roles. The list is oldest-first and paginated; it has no status-filter
parameter. Task details show the available workflow/execution references,
membership IDs, assignment, due/creation/decision timestamps, and existing
decision comments. Links to workflow and execution pages are shown only when
the current membership also has the corresponding read permission.

| Method and path | Permission | Frontend behavior |
|---|---|---|
| `GET /api/v1/tenants/{tenantId}/approval-tasks?page=&size=` | `APPROVAL_TASK_READ` | Loads the current membership's pending tasks, directly or role assigned; page is non-negative and size is 1–100. |
| `GET /api/v1/tenants/{tenantId}/approval-tasks/{taskId}` | `APPROVAL_TASK_READ` | Loads task references, status, assignment, and timestamps; backend verifies the task is assigned to the active membership or one of its roles. |
| `GET /api/v1/tenants/{tenantId}/approval-tasks/{taskId}/decisions` | `APPROVAL_TASK_READ` | Loads chronological decisions with deciding membership IDs, timestamps, and optional comments. |
| `POST /api/v1/tenants/{tenantId}/approval-tasks/{taskId}/approve` | `APPROVAL_DECIDE` | Confirms and records approval with an optional comment; backend enforces assignment, task/workflow state, and self-approval policy. |
| `POST /api/v1/tenants/{tenantId}/approval-tasks/{taskId}/reject` | `APPROVAL_DECIDE` | Confirms and records rejection with an optional comment; backend enforces the same authorization and state rules. |

Decision comments are optional and limited to 2,000 characters; whitespace-only
comments are stored as absent. The UI displays the backend's `EXPIRED` status
and disables decisions for expired tasks. The entity supports `EXPIRED`, but
the current approval service does not transition tasks based on `dueAt` or
reject a decision solely because its due date passed. If a task is past due but
still `PENDING`, the UI labels it past due and leaves the final state check to
the backend. The response includes membership IDs, not user display names, and
does not contain approval-step context; the frontend does not invent these
values. A 409 response refreshes the task and history to reflect already-decided
or otherwise unavailable tasks.

Approval inbox tests cover tenant-scoped pagination, role assignment display,
details and decision history, approve/reject confirmation and comments,
permission restrictions, expired and overdue handling, backend validation
errors, conflicts, loading, empty, and sanitized API-error states.

## Phase 5.8 integration verification

The following records the previous Stage 5.8 verification; it is historical
evidence rather than a result of the current Stage 8 checks:

- Frontend at that stage: `npm run lint`, `npm run typecheck`, `npm test` (66 tests), and
  `npm run build` passed. The production build reports a non-fatal JavaScript
  chunk-size warning. One initial full test run during a concurrent backend
  build timed out in an authentication test; that test passed alone and the
  full suite passed on rerun.
- Backend: `.\mvnw.cmd clean verify` from `backend` passed 62 tests using
  PostgreSQL Testcontainers. Flyway validated and applied V1–V11 in the
  disposable test database.
- Live API integration: the packaged Spring Boot app and Vite dev server were
  run against a separate, disposable PostgreSQL container. Requests through
  Vite's `/api` proxy verified registration/login, session restoration,
  dynamic CSRF, workflow create/update/definition validation/publish and
  published immutability, execution history/details/cancellation, approval
  inbox/details/approve/reject/history, and selected 401/403/404 security
  cases. No production or configured local database was used.
- Browser E2E: the frontend has a Playwright configuration and an
  authentication/workflow/approval journey. `npm run test:e2e` invokes the
  backend `LiveFrontendIntegrationTest`, which starts the frontend and runs the
  Playwright journey against a disposable Testcontainers database.

The live checks verified logout invalidation, not an idle-timeout expiration.
Passing these checks does not replace a formal security review or establish
production readiness.
