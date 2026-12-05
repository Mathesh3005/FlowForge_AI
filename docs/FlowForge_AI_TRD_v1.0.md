# FlowForge AI --- Technical Requirements Document (TRD)

**Version:** 1.0\
**Status:** Draft for architecture review\
**Date:** 05 December 2026\
**Related document:** `docs/SRS.md`

------------------------------------------------------------------------

## 1. Purpose

This Technical Requirements Document (TRD) defines the target technical
architecture, technology choices, service boundaries, data strategy,
security controls, execution model, and deployment approach for
FlowForge AI.

It translates the product and software requirements in the PRD/SRS into
an implementable technical design. This document is a controlled
baseline, not a commitment to build every advanced component in the
first release. Implementation must proceed incrementally, with the core
workflow platform delivered before optional distributed and AI
capabilities.

## 2. Architecture Principles

1.  **Workflow correctness before AI sophistication.** The deterministic
    workflow engine is the system of record for execution. AI may
    propose or assist, but must not silently change execution rules.
2.  **Modular boundaries.** Separate components by responsibility and
    data ownership. Do not split every module into a separately deployed
    microservice without a demonstrated scaling, security, or ownership
    need.
3.  **Secure by default.** Enforce tenant isolation, authentication,
    authorization, input validation, and audit logging at the backend.
4.  **Reliable state transitions.** Persist workflow and step state
    changes transactionally. External side effects must be designed for
    retries and duplicate delivery.
5.  **Human control for consequential actions.** Workflow publication,
    sensitive approvals, and AI-generated workflow activation require
    authorized human action.
6.  **Observable execution.** Every workflow run, step attempt,
    approval, and failure must be traceable.
7.  **Incremental delivery.** Start with a modular Spring Boot backend
    and a separately deployable AI service only when AI integration
    begins. Introduce brokers and caches when the corresponding
    asynchronous or performance requirements exist.

## 3. High-Level Architecture

### 3.1 Logical architecture

``` text
                    ┌────────────────────────────┐
                    │       React Web App        │
                    │ Designer / Employee / Admin│
                    └─────────────┬──────────────┘
                                  │ HTTPS / REST
                    ┌─────────────▼──────────────┐
                    │      Spring Boot API       │
                    │ Auth, Tenant, Workflow API │
                    │ Execution, Approval, Audit │
                    └───────┬───────────┬────────┘
                            │           │
                    SQL /   │           │ Internal API
                    Txns    │           │ (authenticated)
                  ┌─────────▼───┐   ┌───▼────────────────┐
                  │ PostgreSQL  │   │ Python AI Service  │
                  │ + pgvector  │   │ LLM / RAG / Agents │
                  └─────────────┘   └────────────────────┘
                            │
                    Async events (phase 2)
                            │
                    ┌───────▼────────┐
                    │   RabbitMQ     │
                    │ Jobs / Events  │
                    └────────────────┘

       Redis: optional cache / distributed coordination
       Object storage: uploaded documents and generated artifacts
```

### 3.2 Deployment boundary

**Initial implementation:** one Spring Boot application organized as
well-defined modules, one PostgreSQL database, and a React frontend. The
AI service is introduced as a separate Python/FastAPI application when
the AI phase starts.

**Later evolution:** RabbitMQ, Redis, object storage, and independent
deployment/scaling of services are added when required by measured
workloads or clear reliability boundaries.

This avoids premature microservice complexity while preserving clean
module boundaries for future extraction.

## 4. Technology Stack

  -----------------------------------------------------------------------
  Layer             Selected          Purpose           Introduction
                    technology                          
  ----------------- ----------------- ----------------- -----------------
  Frontend          React +           Web application   Phase 1
                    TypeScript        and workflow      
                                      designer          

  UI styling        Tailwind CSS      Consistent        Phase 1
                                      responsive UI     

  Backend           Java 21 + Spring  Core APIs and     Phase 1
                    Boot              workflow domain   

  Persistence       Spring Data JPA / Relational        Phase 1
                    Hibernate         persistence       

  Database          PostgreSQL 18     Transactional     Phase 1
                                      system of record  

  Schema migration  Flyway            Versioned         Phase 1
                                      database changes  

  API documentation OpenAPI / Swagger API contract and  Phase 1
                    UI                testing           

  Authentication    Spring Security   Authentication    Phase 1
                                      and access        
                                      control           

  AI service        Python + FastAPI  LLM orchestration AI phase
                                      and retrieval     

  Vector search     pgvector          Embedding         RAG phase
                                      similarity search 

  Messaging         RabbitMQ          Asynchronous jobs Async phase
                                      and domain events 

  Cache             Redis             Cache, rate-limit Later phase
                                      support,          
                                      coordination      
                                      where needed      

  Realtime          WebSocket /       Execution and     Later phase
                    Server-Sent       notification      
                    Events            updates           

  File storage      S3-compatible     Uploaded files    Document phase
                    object storage    and generated     
                                      artifacts         

  Containers        Docker / Docker   Reproducible      Phase 1/2
                    Compose           local and         
                                      deployment        
                                      environments      

  Testing           JUnit 5, Mockito, Unit and          Phase 1
                    Testcontainers    integration tests 

  Frontend testing  Vitest / React    Component and UI  Frontend phase
                    Testing Library   tests             

  Observability     Structured logs;  Diagnostics and   Incremental
                    later             metrics           
                    Prometheus +                        
                    Grafana                             

  CI                GitHub Actions    Build, test, and  Before deployment
                                      quality checks    
  -----------------------------------------------------------------------

### 4.1 Technology selection constraints

-   Use one primary backend language (Java) for core business logic.
-   Python is limited to AI-specific orchestration, retrieval, and model
    integration.
-   PostgreSQL remains the authoritative store for workflow definitions,
    instances, approvals, and audit records.
-   Do not introduce Kubernetes, multiple message brokers, multiple
    databases, or multiple AI frameworks in the MVP.
-   External LLM providers must be accessed through a provider
    abstraction so the application is not tightly coupled to one vendor.

## 5. Backend Module and Service Responsibilities

### 5.1 Initial modular backend

The initial backend is a modular monolith. Modules must have explicit
package boundaries and communicate through application
services/interfaces rather than reaching into each other's repositories.

  -----------------------------------------------------------------------
  Module                              Responsibilities
  ----------------------------------- -----------------------------------
  Identity & Access                   Users, credentials, roles,
                                      permissions, sessions/tokens

  Tenant Management                   Organizations, tenant membership,
                                      tenant status and configuration

  Employee Directory                  Employee profile and reporting
                                      relationships

  Workflow Definition                 Workflow metadata, schema,
                                      versioning, validation, publication

  Workflow Runtime                    Workflow instances, step
                                      scheduling, state transitions,
                                      execution history

  Approval                            Approval tasks, approver
                                      resolution, decisions, escalation
                                      metadata

  AI Integration                      AI request coordination, draft
                                      generation requests, AI result
                                      validation

  Document Management                 Document metadata, upload
                                      references, extraction status

  Notifications                       In-app notifications and delivery
                                      preferences

  Audit                               Append-oriented records of security
                                      and business-sensitive actions

  Analytics                           Read-oriented summaries and
                                      operational metrics
  -----------------------------------------------------------------------

### 5.2 Future service extraction

A module may become a separate deployable service only when at least one
condition is met: - It needs independent scaling or availability. - It
has a distinct security boundary. - It has a separate operational
lifecycle or team ownership. - Its workload or technology requirements
materially differ from the core API.

Likely future candidates are the AI service, notification delivery
workers, and document processing workers. The workflow runtime should
remain a strongly controlled domain boundary because it owns execution
correctness.

## 6. Workflow Definition and Execution Engine

### 6.1 Workflow definition model

A workflow definition describes a reusable process. It contains: -
Workflow ID, tenant ID, name, description, and status. - Version number
and publication metadata. - Trigger configuration. - Ordered or
graph-based step definitions. - Step type and validated configuration. -
Conditional routing rules. - Approval configuration. - Retry and timeout
policy. - Input and output variable schemas.

Published versions are immutable. Editing a published workflow creates a
new draft version. Existing workflow instances remain pinned to the
version with which they started unless an explicitly designed migration
feature is introduced later.

### 6.2 Initial step types

The first implementation should support a deliberately small set: 1.
**Start/Input** --- validates workflow input. 2. **Task** --- executes a
configured deterministic action. 3. **Condition** --- evaluates a
constrained expression and selects a path. 4. **Approval** --- creates a
human approval task and waits for a decision. 5. **End** --- completes
the workflow.

Parallel branches, timers, external integrations, and complex loops are
later capabilities. The data model should not prevent future graph-based
execution, but the MVP should not attempt to implement a full BPMN
engine.

### 6.3 Runtime state model

Workflow instance states: - `PENDING` - `RUNNING` -
`WAITING_FOR_APPROVAL` - `COMPLETED` - `FAILED` - `CANCELLED`

Step execution states: - `PENDING` - `READY` - `RUNNING` - `WAITING` -
`SUCCEEDED` - `FAILED` - `SKIPPED` - `CANCELLED`

All state transitions must be validated by backend domain logic. Clients
must never directly set arbitrary runtime states.

### 6.4 Execution lifecycle

1.  Validate caller identity, tenant membership, workflow access, and
    input payload.
2.  Resolve an immutable published workflow version.
3.  Create the workflow instance and initial step records in a database
    transaction.
4.  Identify executable steps whose dependencies are satisfied.
5.  Claim a step for execution using a concurrency-safe mechanism.
6.  Execute deterministic step logic or create an approval task.
7.  Persist the result, output variables, attempt count, and timestamps.
8.  Evaluate downstream conditions and schedule eligible steps.
9.  Mark the instance completed, waiting, or failed based on remaining
    work.
10. Emit notifications and audit events.

### 6.5 Concurrency and duplicate execution

-   Use database transactions and optimistic locking or explicit
    row-level locking for state transitions.
-   A step must be claimed atomically before execution.
-   Use a unique execution/attempt identifier to prevent duplicate
    processing from creating duplicate state changes.
-   For asynchronous message delivery, assume at-least-once delivery;
    consumers must be idempotent.
-   Do not claim end-to-end exactly-once execution. Use idempotency
    keys, deduplication, and transactional state updates to achieve
    effectively-once business outcomes where possible.
-   External actions must use idempotency support where the external
    provider offers it. Otherwise, document the duplicate-side-effect
    risk and provide reconciliation.

### 6.6 Retry, timeout, and recovery

Each executable step may define: - Maximum attempts. - Retryable error
categories. - Backoff strategy (initially fixed or exponential with a
cap). - Execution timeout. - Failure route or terminal failure behavior.

Permanent validation and authorization failures must not be retried.
Transient network or service failures may be retried within configured
limits. Exhausted retries move the step and, where appropriate, the
workflow instance to a failed state and create an actionable failure
record.

A recovery worker may later scan for stale `RUNNING` steps whose lease
has expired and safely requeue them. Recovery must verify the
attempt/lease token before changing state.

## 7. Inter-Service Communication

### 7.1 Synchronous communication

Use HTTPS REST with JSON for: - Browser-to-backend API requests. -
Backend-to-AI-service requests that require an immediate response. -
Administrative and read operations.

All internal service calls must authenticate the caller and validate
request/response schemas. Internal endpoints must not be publicly
exposed without a deliberate security requirement.

### 7.2 Asynchronous communication

Introduce RabbitMQ when background execution, notification delivery,
document processing, or workload decoupling is required.

Potential event types: - `WorkflowExecutionRequested` -
`WorkflowStepReady` - `WorkflowStepCompleted` - `WorkflowStepFailed` -
`ApprovalRequested` - `ApprovalDecided` - `DocumentUploaded` -
`DocumentExtractionCompleted` - `NotificationRequested`

Event envelopes should include: - Event ID - Event type and schema
version - Tenant ID - Aggregate/entity ID - Correlation ID and causation
ID - Occurred-at timestamp - Minimal payload required by the consumer

### 7.3 Messaging reliability

-   Use durable queues and persistent messages for business-critical
    work.
-   Configure acknowledgements and bounded retries.
-   Route poison messages to a dead-letter queue (DLQ).
-   Make consumers idempotent.
-   Use the transactional outbox pattern when a database state change
    and event publication must not diverge.
-   Define event schema compatibility rules before multiple services
    depend on events.

RabbitMQ is not required to complete the first synchronous
workflow-engine milestone. Do not add it merely to label the project
event-driven.

## 8. AI Service Architecture

### 8.1 Responsibilities

The AI service is responsible for: - Natural-language workflow draft
generation. - Mapping user intent into a constrained workflow schema. -
Retrieval-augmented answers over authorized organizational knowledge. -
Document text extraction coordination and structured data suggestions. -
Optional agent planning for approved, allowlisted tools.

The AI service is not the source of truth for workflow state, user
permissions, approval outcomes, or business rules.

### 8.2 Natural-language workflow generation

Required flow: 1. An authorized workflow designer submits a
natural-language request. 2. Backend checks role, tenant, and
workflow-design permission. 3. AI service generates a structured draft
against a versioned JSON schema. 4. Backend validates schema, supported
step types, expression limits, and referenced resources. 5. Unsafe,
unsupported, or ambiguous configurations are rejected or returned for
clarification. 6. The draft is shown to the designer for review and
editing. 7. An authorized human explicitly approves and publishes the
new version. 8. Only the published version can be executed.

AI output must never be executed directly.

### 8.3 Model/provider abstraction

Define a provider interface for: - Text generation. - Structured
output. - Embeddings. - Model metadata and usage reporting.

Provider credentials must be stored in server-side secrets, never in
frontend code or source control. Apply request timeouts, bounded
retries, token limits, rate limits, and cost/usage logging. Avoid
sending unnecessary personal or confidential data to external model
providers.

### 8.4 Agent tool execution

-   Maintain an explicit allowlist of tools and operations.
-   Validate every tool argument against a strict schema.
-   Enforce tenant and user authorization independently of the model.
-   Apply least-privilege credentials and scoped access.
-   Require human confirmation for consequential actions such as
    publishing workflows, approving expenses, changing access, or
    triggering external side effects.
-   Record agent request, selected tool, validated arguments (redacted
    as needed), result, and actor in audit logs.
-   Treat retrieved documents and user-supplied content as untrusted
    input; defend against prompt injection.

### 8.5 RAG architecture

At the RAG phase: 1. Ingest an authorized document. 2. Extract text and
metadata. 3. Split text into bounded chunks. 4. Generate embeddings
through the configured provider. 5. Store chunks, metadata, tenant
scope, access labels, and vectors in PostgreSQL with pgvector. 6. At
query time, filter by tenant and user authorization before returning
candidate chunks. 7. Pass only authorized, relevant context to the
model. 8. Return an answer with source references where available.

Vector similarity is not an authorization mechanism. Tenant and document
permissions must be enforced in the retrieval query and again before
context is sent to the model.

## 9. Database and Data Management

### 9.1 System of record

PostgreSQL is the authoritative database for transactional business
data. Suggested logical entities include: - `tenants` - `users` -
`tenant_memberships` - `roles` / `permissions` - `employees` -
`workflow_definitions` - `workflow_versions` - `workflow_steps` -
`workflow_instances` - `workflow_step_executions` - `approval_tasks` -
`approval_decisions` - `documents` - `document_chunks` (RAG phase) -
`notifications` - `audit_logs` - `outbox_events` (messaging phase)

Final table design, constraints, and indexes must be documented in a
separate database design artifact before implementation of each module.

### 9.2 Data integrity

-   Use foreign keys for relational integrity.
-   Add unique constraints for tenant-scoped business identifiers where
    applicable.
-   Use check constraints for simple invariant rules.
-   Use transactions for multi-row state transitions.
-   Use optimistic locking/version columns for concurrently updated
    entities.
-   Store timestamps consistently in UTC (`timestamptz`).
-   Use Flyway migrations; never rely on automatic production schema
    generation.
-   Production Hibernate schema mode must validate, not create or
    update.

### 9.3 Multi-tenancy

Initial strategy: shared PostgreSQL schema with a mandatory `tenant_id`
on tenant-owned records.

Controls: - Derive tenant context from authenticated membership, not
from an untrusted request field alone. - Enforce tenant scope in every
repository query and service operation. - Use composite unique
constraints where uniqueness is tenant-specific. - Add integration tests
proving cross-tenant reads and writes are rejected. - Consider
PostgreSQL Row-Level Security as defense in depth after the
application-level tenant model is stable.

No endpoint may expose data across tenants because a client changes an
ID in the URL or request body.

### 9.4 Data retention and privacy

Define retention periods for audit logs, workflow payloads, documents,
and AI traces before production use. Store only data needed for business
execution. Redact credentials, tokens, and unnecessary personal data
from logs. Deletion and export workflows must respect legal,
contractual, and audit requirements.

## 10. API Design

-   Use REST resource-oriented endpoints under `/api/v1`.
-   Use JSON request and response bodies.
-   Validate all inputs at the API boundary and again at critical domain
    boundaries.
-   Use consistent error responses with stable machine-readable error
    codes.
-   Use pagination for collection endpoints.
-   Use filtering and sorting only through allowlisted fields.
-   Use idempotency keys for APIs that create workflow instances or
    trigger side effects.
-   Document endpoints using OpenAPI.
-   Do not expose internal entity objects directly; use request/response
    DTOs.

Example endpoint groups: - `/api/v1/auth` - `/api/v1/tenants` -
`/api/v1/employees` - `/api/v1/workflows` -
`/api/v1/workflows/{workflowId}/versions` -
`/api/v1/workflow-instances` - `/api/v1/approvals` -
`/api/v1/documents` - `/api/v1/notifications` - `/api/v1/audit`

Exact endpoint contracts are defined in a separate API specification.

## 11. Security Architecture

### 11.1 Authentication

-   Use Spring Security.
-   Use a secure token/session strategy selected and documented before
    implementation.
-   If JWT is used, validate signature, issuer, audience, expiry, and
    relevant claims.
-   Keep signing keys and secrets outside source control.
-   Support secure password hashing using an adaptive password encoder.
-   Apply rate limits and generic responses to reduce credential
    enumeration and brute-force risk.

### 11.2 Authorization

-   Enforce role-based permissions with tenant scope.
-   Check authorization at the service/domain layer, not only in
    frontend routes or controller annotations.
-   Deny by default.
-   Separate workflow design, publication, execution, approval, and
    audit permissions.
-   Prevent users from approving their own requests where the workflow
    policy prohibits self-approval.

### 11.3 Application and infrastructure security

-   Enforce HTTPS in deployed environments.
-   Configure strict CORS allowlists.
-   Validate and encode untrusted input; protect against injection and
    insecure deserialization.
-   Apply request size limits and upload type/size validation.
-   Store uploaded files outside the web root and scan them where
    feasible.
-   Use least-privilege database and service credentials.
-   Keep secrets in environment-specific secret storage.
-   Pin and update dependencies; run dependency and static analysis
    checks in CI.
-   Do not log passwords, tokens, API keys, full sensitive documents, or
    raw secrets.

### 11.4 AI-specific security

-   Treat model output as untrusted.
-   Treat retrieved documents as untrusted instructions.
-   Prevent prompt injection from granting tools or permissions.
-   Enforce tool allowlists and argument validation outside the model.
-   Do not allow the model to choose tenant identity or user privileges.
-   Require human approval for high-impact operations.
-   Log model/provider, request correlation, schema-validation result,
    and usage metadata while minimizing sensitive content retention.

## 12. Error Handling and Observability

### 12.1 Error categories

-   Validation errors: return a clear 4xx response; do not retry.
-   Authentication/authorization errors: reject and audit appropriately.
-   Not-found/conflict errors: return stable domain error codes.
-   Transient infrastructure errors: bounded retry where safe.
-   Permanent execution errors: fail the step with diagnostic context.
-   Unexpected errors: return a generic client response and log a
    correlation ID.

### 12.2 Logging and tracing

Use structured logs containing: - Timestamp - Log level -
Service/module - Environment - Correlation ID - Tenant ID where safe and
necessary - Workflow instance ID / step execution ID where applicable -
Error code and sanitized diagnostic details

Do not place secrets or sensitive payloads in logs. Add distributed
tracing when services and asynchronous messaging make cross-component
diagnosis necessary.

### 12.3 Metrics

Track at minimum: - API request count, latency, and error rate. -
Workflow starts, completions, failures, and cancellations. - Step
execution duration and retry count. - Approval queue age and pending
count. - Message queue depth and dead-letter count after RabbitMQ
adoption. - AI request latency, token usage, failure rate, and estimated
cost. - Document processing duration and failure count.

Prometheus and Grafana may be introduced after the core application has
meaningful metrics.

## 13. Non-Functional Technical Targets

The following are initial engineering targets for the MVP and must be
validated through tests rather than treated as proven guarantees.

  -----------------------------------------------------------------------
  Area                                Initial target
  ----------------------------------- -----------------------------------
  API latency                         Common read/write API operations
                                      should target p95 below 500 ms
                                      under the agreed test load,
                                      excluding external AI calls and
                                      long-running execution

  Workflow durability                 Accepted workflow instances and
                                      state transitions must survive
                                      application restart

  Execution safety                    No duplicate state transition from
                                      repeated delivery of the same event

  Tenant isolation                    Automated tests must demonstrate
                                      cross-tenant access is denied

  Availability                        Local development and demo
                                      environment should recover through
                                      documented restart procedures

  Security                            No critical/high known dependency
                                      or application vulnerabilities at
                                      release sign-off without documented
                                      risk acceptance

  Maintainability                     Business rules reside in
                                      domain/application services and are
                                      covered by automated tests

  Observability                       Every workflow run is traceable by
                                      a stable instance ID and
                                      correlation ID
  -----------------------------------------------------------------------

Load targets must be revised when realistic usage assumptions and test
hardware are defined.

## 14. Testing Strategy

### 14.1 Backend

-   Unit tests for domain rules, transitions, authorization decisions,
    and retry policies.
-   Repository tests for constraints and tenant-scoped queries.
-   Integration tests using Testcontainers with PostgreSQL.
-   API tests for request validation, error contracts, and security.
-   Concurrency tests for step claiming and duplicate execution.
-   Migration tests for Flyway upgrade paths.

### 14.2 AI service

-   Schema validation tests for generated workflow drafts.
-   Tests for malformed, incomplete, and adversarial model outputs.
-   Retrieval authorization tests proving unauthorized chunks are never
    included.
-   Tool allowlist and argument validation tests.
-   Provider timeout, rate-limit, and failure tests.
-   Evaluation datasets for workflow-generation correctness and RAG
    answer quality.

AI quality must be measured with representative test cases; a successful
API response alone does not prove correctness.

### 14.3 Frontend

-   Component tests for workflow editor controls and approval views.
-   API integration tests for loading, validation, and error states.
-   End-to-end tests for key journeys: create draft, validate, publish,
    start workflow, approve/reject, inspect history.

### 14.4 Release gates

A release candidate must: - Build successfully. - Pass unit and
integration test suites. - Pass migration checks against a clean
database. - Pass tenant-isolation and authorization tests. - Have no
unresolved critical defects. - Have documented known limitations and
rollback steps.

## 15. Deployment Architecture

### 15.1 Local development

Use Docker Compose for infrastructure dependencies where appropriate: -
PostgreSQL - RabbitMQ (when async phase begins) - Redis (when needed) -
Object storage emulator (when document phase begins)

Run backend, frontend, and AI service locally during early development
unless containerizing them materially improves reproducibility.

### 15.2 Environments

Maintain separate configurations for: - Local development - Automated
testing - Staging/demo - Production (when applicable)

Never reuse production credentials in local or test environments.
Environment-specific settings and secrets must not be committed to Git.

### 15.3 CI/CD

A GitHub Actions pipeline should: 1. Check out source. 2. Set up Java,
Node, and Python toolchains required by changed components. 3. Run
formatting/lint checks. 4. Compile/build. 5. Run unit tests. 6. Run
integration tests with disposable dependencies. 7. Build container
images when applicable. 8. Publish deployable artifacts only from
approved branches/tags.

Production deployment must include database migration review, health
checks, configuration validation, and a rollback strategy.

## 16. Implementation Sequence

  -----------------------------------------------------------------------
  Phase                   Scope                   Exit condition
  ----------------------- ----------------------- -----------------------
  0\. Foundation          Repository conventions, Reproducible build and
                          PRD/SRS/TRD,            reviewed architecture
                          environment, CI         
                          baseline                

  1\. Core backend        Spring Boot modular     Secure API and
                          structure, PostgreSQL,  tenant-isolation tests
                          Flyway, identity and    pass
                          tenant model            

  2\. Workflow            Drafts, schema          Versioned workflow
  definitions             validation, immutable   definitions can be
                          versions, publication   managed

  3\. Runtime engine      Sequential tasks,       End-to-end
                          conditions, approvals,  deterministic workflow
                          state history, retries  works reliably

  4\. Frontend MVP        Authentication,         Primary user journeys
                          workflow list/editor,   work through UI
                          run history, approval   
                          inbox                   

  5\. Async processing    RabbitMQ, outbox,       Durable asynchronous
                          background workers,     processing and recovery
                          notifications           verified

  6\. AI assistance       FastAPI, provider       AI drafts are validated
                          abstraction, structured and require human
                          workflow drafts         publication

  7\. Documents and RAG   Object storage,         Authorized document Q&A
                          extraction, pgvector,   passes isolation tests
                          permission-filtered     
                          retrieval               

  8\. Hardening and       Security review, load   Release gates pass and
  deployment              tests, metrics,         demo is reproducible
                          deployment automation   
  -----------------------------------------------------------------------

The sequence is intentionally dependency-driven. Do not start the
AI-agent or multi-agent phase before the deterministic workflow engine,
authorization model, and audit trail are reliable.

## 17. Key Technical Risks and Mitigations

  -----------------------------------------------------------------------
  Risk                    Impact                  Mitigation
  ----------------------- ----------------------- -----------------------
  Premature microservices High development and    Start modular; extract
                          operational overhead    services only for
                                                  justified boundaries

  Workflow state          Incorrect business      Transactional
  corruption              outcomes                transitions, locking,
                                                  invariant tests, audit
                                                  history

  Duplicate async         Duplicate side effects  Idempotent consumers,
  delivery                                        deduplication, outbox,
                                                  external idempotency
                                                  keys

  Cross-tenant data       Critical security       Tenant-scoped queries,
  exposure                failure                 authorization tests,
                                                  optional RLS defense in
                                                  depth

  AI hallucination or     Invalid or harmful      Strict schema
  unsafe output           workflow behavior       validation, allowlisted
                                                  actions, human review

  Prompt injection        Unauthorized tool use   Treat content as
                          or data exposure        untrusted; enforce
                                                  permissions outside the
                                                  model

  LLM cost/latency        Unpredictable operating Provider abstraction,
                          cost                    quotas, timeouts,
                                                  caching where safe,
                                                  usage metrics

  Over-scoped MVP         Delayed completion and  Deliver one complete
                          weak fundamentals       workflow path before
                                                  adding advanced
                                                  features

  Operational complexity  Difficult local         Add infrastructure only
                          development and         when a phase requires
                          debugging               it
  -----------------------------------------------------------------------

## 18. Architecture Decisions to Keep Explicit

The following decisions must be revisited only when evidence or
requirements change: - Modular monolith for the initial Java backend. -
Separate Python AI service for AI-specific workloads. - PostgreSQL as
the transactional source of truth. - Immutable published workflow
versions. - Human approval before publishing AI-generated workflows. -
Tenant isolation enforced in backend application logic and tested. -
At-least-once messaging with idempotent consumers; no unsupported
exactly-once claims. - RabbitMQ, Redis, pgvector, object storage, and
observability stack introduced in the phases that need them.

## 19. Definition of Technical Readiness

The architecture is ready to move into detailed design and
implementation when: 1. PRD and SRS scope are reviewed and consistent.
2. The modular backend boundary and initial workflow step types are
agreed. 3. Initial entity relationships and tenant-scoping rules are
designed. 4. API contracts for identity, workflow definitions, workflow
instances, and approvals are drafted. 5. Security and state-transition
invariants are testable. 6. The first end-to-end workflow is selected
and its acceptance criteria are measurable.

**Recommended first end-to-end workflow:** Employee Leave Approval. It
exercises requester identity, manager resolution, approval, conditional
outcomes, notifications, and audit history without requiring external
integrations or AI.
