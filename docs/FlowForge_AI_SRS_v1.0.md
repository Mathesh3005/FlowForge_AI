# FlowForge AI

## Software Requirements Specification (SRS)

**Document ID:** FFAI-SRS-001\
**Version:** 1.0\
**Status:** Baseline draft for architecture review\
**Product:** AI-Powered Enterprise Workflow Orchestration and Automation
Platform\
**Date:** 5 December 2026

------------------------------------------------------------------------

## 1. Introduction

### 1.1 Purpose

This Software Requirements Specification defines the functional,
non-functional, interface, data, security, and operational requirements
for FlowForge AI.

It is the baseline reference for system architecture, database design,
API contracts, implementation, verification, and acceptance testing.
Requirements are assigned unique identifiers so that implementation and
tests can be traced back to them.

### 1.2 Product Scope

FlowForge AI is a multi-tenant enterprise platform for designing,
executing, monitoring, and improving business workflows. It combines
deterministic workflow rules with AI-assisted workflow creation,
document understanding, and operational analysis.

The platform will support: - Visual and natural-language-assisted
workflow definition. - Versioned workflow definitions and controlled
publication. - Conditional, sequential, and parallel execution. - Human
approval and task assignment. - Asynchronous execution and recovery. -
AI-assisted document extraction and workflow recommendations. -
Tenant-aware access control and auditability. - Operational dashboards
and execution analytics.

AI is an assistive component. It must not bypass authorization,
validation, workflow rules, or configured human approvals.

### 1.3 Goals

-   Reduce manual coordination in repetitive business processes.
-   Make workflow execution observable and recoverable.
-   Allow authorised users to configure workflows without changing
    application code.
-   Use AI to reduce workflow authoring and document-processing effort.
-   Provide traceable, secure processing across multiple organisations.

### 1.4 Out of Scope for the Initial Release

The following are not required for the first production-capable
release: - Autonomous financial transfers or payroll execution. - AI
making final employment, financial, or compliance decisions. - A
general-purpose replacement for every enterprise BPM product. - Training
foundation models from scratch. - Kubernetes-based deployment. - A
marketplace for third-party workflow plugins. - Guaranteed exactly-once
delivery across distributed infrastructure.

These may be evaluated in later releases.

### 1.5 Definitions and Acronyms

  -----------------------------------------------------------------------
  Term                                Definition
  ----------------------------------- -----------------------------------
  Tenant                              An organisation using the platform,
                                      with logically isolated data.

  Workflow                            A versioned definition of steps,
                                      transitions, conditions, and
                                      approvals.

  Workflow instance                   One execution of a published
                                      workflow definition.

  Workflow version                    An immutable published revision of
                                      a workflow definition.

  Step                                A unit of work within a workflow.

  Execution attempt                   One attempt to execute a step.

  Human-in-the-loop (HITL)            A required human review or approval
                                      in an automated process.

  Agent                               An AI component assigned a
                                      constrained task.

  RAG                                 Retrieval-Augmented Generation;
                                      generation grounded in retrieved
                                      authorised content.

  RBAC                                Role-Based Access Control.

  ABAC                                Attribute-Based Access Control.

  DLQ                                 Dead-Letter Queue.

  Idempotency                         Repeating an operation with the
                                      same key does not create duplicate
                                      effects.

  SLA                                 Service-Level Agreement.
  -----------------------------------------------------------------------

------------------------------------------------------------------------

## 2. Overall Description

### 2.1 Product Perspective

FlowForge AI is a browser-based SaaS platform backed by independently
deployable logical services. Services communicate synchronously through
authenticated APIs where an immediate response is required and
asynchronously through a message broker for long-running or decoupled
work.

The initial implementation may run as a small Docker Compose deployment.
Service boundaries and contracts must nevertheless be explicit so that
components can be scaled or deployed independently later.

### 2.2 User Classes

  -----------------------------------------------------------------------
  User class              Description             Typical permissions
  ----------------------- ----------------------- -----------------------
  Platform Administrator  Operates the FlowForge  Platform configuration,
                          platform.               tenant lifecycle,
                                                  platform health.

  Organization Owner      Owns an organisation    Tenant settings, user
                          tenant.                 administration,
                                                  workflow governance.

  Organization Admin      Configures organisation Users, departments,
                          resources.              roles, workflow
                                                  configuration.

  Workflow Designer       Creates and maintains   Draft, validate, test,
                          workflows.              publish workflows
                                                  subject to policy.

  Manager / Approver      Reviews assigned        Approve, reject,
                          approval tasks.         request changes,
                                                  delegate where
                                                  permitted.

  Employee / Requester    Initiates business      Submit requests, upload
                          processes.              permitted documents,
                                                  view own requests.

  Auditor / Compliance    Reviews records.        Read-only access to
  Viewer                                          authorised audit and
                                                  execution records.
  -----------------------------------------------------------------------

A user may hold more than one role. Permissions are scoped to a tenant
and, where applicable, to a department or resource.

### 2.3 Operating Environment

-   Frontend: supported modern desktop browsers.
-   Frontend technology: React and TypeScript.
-   Core services: Java 21 and Spring Boot.
-   AI service: Python and FastAPI.
-   Primary relational database: PostgreSQL 18.
-   Vector search: pgvector extension, subject to deployment
    compatibility.
-   Message broker: RabbitMQ.
-   Cache and short-lived coordination data: Redis.
-   Object storage: S3-compatible storage.
-   Container runtime: Docker.
-   Deployment target: cloud infrastructure, with local development
    supported through Docker Compose.

### 2.4 Design and Implementation Constraints

-   All tenant-owned records must be tenant-scoped.
-   Published workflow versions must be immutable.
-   AI output must be treated as untrusted input.
-   Workflow actions must pass server-side validation and authorization.
-   Long-running work must not depend on a browser request remaining
    open.
-   Secrets must not be committed to source control.
-   Database schema changes must be versioned and applied through
    migrations.
-   APIs must be documented and versioned.
-   Critical state transitions must be auditable.

### 2.5 Assumptions and Dependencies

-   Each organisation supplies valid users and business configuration.
-   An external LLM provider may be used for AI capabilities.
-   AI provider availability, latency, pricing, and rate limits are
    external dependencies.
-   Email delivery and object storage depend on configured providers.
-   The platform operator provides secure secrets management and backups
    in deployed environments.
-   The initial release targets a limited set of configurable workflow
    step types.

------------------------------------------------------------------------

## 3. System Context and High-Level Components

The logical system consists of the following components:

1.  **Web Application:** User interface for requesters, designers,
    approvers, administrators, and auditors.
2.  **API Gateway / Edge Layer:** Entry point for routing, request
    limits, correlation identifiers, and authentication enforcement.
3.  **Identity and Tenant Service:** Authentication integration, users,
    memberships, roles, tenant configuration, and access policies.
4.  **Workflow Definition Service:** Draft management, validation,
    versioning, and publication.
5.  **Workflow Orchestration Service:** Workflow instance lifecycle,
    state transitions, timers, branching, parallel paths, and recovery
    coordination.
6.  **Worker / Connector Services:** Execute approved step types such as
    notifications, document processing, and internal business actions.
7.  **Approval Service:** Human task queues, decisions, comments, due
    dates, and delegation rules.
8.  **AI Service:** Constrained AI operations such as workflow-draft
    generation, document extraction, and grounded question answering.
9.  **Notification Service:** In-app and email notifications.
10. **Audit and Observability Components:** Append-only business audit
    records, structured logs, metrics, and distributed traces.

These are logical service boundaries. Deployment topology may evolve
after load, reliability, and operational requirements are measured.

------------------------------------------------------------------------

## 4. Functional Requirements

Priority definitions: - **P0 -- Must:** Required for the initial usable
release. - **P1 -- Should:** Important capability planned after the core
workflow lifecycle. - **P2 -- Could:** Later enhancement.

### 4.1 Identity, Authentication, and Access Control

  -----------------------------------------------------------------------
  ID                      Requirement             Priority
  ----------------------- ----------------------- -----------------------
  FR-IAM-001              The system shall allow  P0
                          users to authenticate   
                          using configured        
                          credentials or an       
                          approved identity       
                          provider.               

  FR-IAM-002              The system shall issue  P0
                          and validate secure     
                          access tokens or        
                          sessions.               

  FR-IAM-003              The system shall        P0
                          support logout and      
                          token/session           
                          invalidation according  
                          to the selected         
                          authentication design.  

  FR-IAM-004              The system shall        P0
                          enforce tenant-scoped   
                          role-based permissions  
                          on every protected      
                          operation.              

  FR-IAM-005              The system shall        P0
                          prevent users from      
                          accessing resources     
                          belonging to another    
                          tenant unless an        
                          explicitly authorised   
                          platform-level          
                          operation permits it.   

  FR-IAM-006              The system shall        P0
                          support organisation    
                          membership and role     
                          assignment by           
                          authorised              
                          administrators.         

  FR-IAM-007              The system shall record P0
                          security-relevant       
                          events such as login    
                          failures, role changes, 
                          and access-policy       
                          changes.                

  FR-IAM-008              The system should       P1
                          support finer-grained   
                          attribute-based         
                          policies for selected   
                          resources.              

  FR-IAM-009              The system should       P1
                          support multi-factor    
                          authentication through  
                          a configured identity   
                          provider.               
  -----------------------------------------------------------------------

### 4.2 Tenant and Organisation Management

  -----------------------------------------------------------------------
  ID                      Requirement             Priority
  ----------------------- ----------------------- -----------------------
  FR-TEN-001              The platform            P0
                          administrator shall be  
                          able to create,         
                          suspend, and reactivate 
                          tenant organisations.   

  FR-TEN-002              Each tenant shall have  P0
                          a unique identifier and 
                          configurable            
                          organisation profile.   

  FR-TEN-003              Tenant administrators   P0
                          shall manage            
                          departments and         
                          organisation-level      
                          settings.               

  FR-TEN-004              The system shall apply  P0
                          tenant isolation to     
                          tenant-owned API        
                          queries, database       
                          operations, files,      
                          events, and background  
                          jobs.                   

  FR-TEN-005              Tenant suspension shall P1
                          prevent normal tenant   
                          operations while        
                          preserving records      
                          according to retention  
                          policy.                 
  -----------------------------------------------------------------------

### 4.3 Employee and Membership Management

  -----------------------------------------------------------------------
  ID                      Requirement             Priority
  ----------------------- ----------------------- -----------------------
  FR-EMP-001              Authorised              P0
                          administrators shall    
                          create, update,         
                          deactivate, and view    
                          employee profiles.      

  FR-EMP-002              Employee records shall  P0
                          be associated with a    
                          tenant and, where       
                          configured, a           
                          department and manager. 

  FR-EMP-003              The system shall        P0
                          support listing,        
                          searching, filtering,   
                          and pagination of       
                          employees.              

  FR-EMP-004              Deactivated users shall P0
                          not initiate new        
                          workflows or approve    
                          tasks unless an         
                          explicit policy permits 
                          a limited action.       

  FR-EMP-005              The system should       P2
                          support bulk employee   
                          import with validation  
                          and an error report.    
  -----------------------------------------------------------------------

### 4.4 Workflow Definition and Versioning

  -----------------------------------------------------------------------
  ID                      Requirement             Priority
  ----------------------- ----------------------- -----------------------
  FR-WFD-001              An authorised designer  P0
                          shall create, edit,     
                          save, and delete an     
                          unpublished workflow    
                          draft.                  

  FR-WFD-002              A workflow definition   P0
                          shall include a name,   
                          description, trigger,   
                          steps, transitions, and 
                          applicable input        
                          schema.                 

  FR-WFD-003              The system shall        P0
                          support sequential      
                          workflow steps.         

  FR-WFD-004              The system shall        P0
                          support conditional     
                          branching based on      
                          validated workflow      
                          data.                   

  FR-WFD-005              The system should       P1
                          support parallel        
                          branches and a defined  
                          join policy.            

  FR-WFD-006              The system shall        P0
                          validate workflow       
                          structure before        
                          publication, including  
                          missing nodes, invalid  
                          transitions,            
                          unreachable required    
                          steps, and unsupported  
                          step types.             

  FR-WFD-007              The system shall        P0
                          prevent publication of  
                          an invalid workflow.    

  FR-WFD-008              Publishing a workflow   P0
                          shall create an         
                          immutable version.      

  FR-WFD-009              Existing workflow       P0
                          instances shall remain  
                          bound to the version    
                          with which they started 
                          unless an explicit      
                          migration feature is    
                          introduced.             

  FR-WFD-010              The system shall retain P0
                          the identity and        
                          timestamp of the user   
                          who created, changed,   
                          validated, and          
                          published each version. 

  FR-WFD-011              The system should       P1
                          provide a visual        
                          workflow designer.      

  FR-WFD-012              The system should allow P1
                          a designer to test a    
                          draft with sample input 
                          without triggering real 
                          external side effects.  
  -----------------------------------------------------------------------

### 4.5 Workflow Initiation and Execution

  -----------------------------------------------------------------------
  ID                      Requirement             Priority
  ----------------------- ----------------------- -----------------------
  FR-EXE-001              An authorised user or   P0
                          configured trigger      
                          shall start a workflow  
                          instance using a        
                          published workflow      
                          version.                

  FR-EXE-002              The system shall        P0
                          validate workflow input 
                          against the published   
                          input schema.           

  FR-EXE-003              Each workflow instance  P0
                          shall have a unique     
                          identifier and          
                          traceable lifecycle     
                          status.                 

  FR-EXE-004              The orchestration       P0
                          service shall execute   
                          supported steps in the  
                          order defined by the    
                          workflow graph and      
                          transition rules.       

  FR-EXE-005              The system shall        P0
                          support conditional     
                          transitions evaluated   
                          by a deterministic      
                          rules evaluator.        

  FR-EXE-006              The system shall        P0
                          persist step status and 
                          execution attempts.     

  FR-EXE-007              The system shall        P0
                          support asynchronous    
                          execution for           
                          long-running steps.     

  FR-EXE-008              The system shall        P0
                          prevent duplicate       
                          business effects when   
                          an execution message is 
                          delivered more than     
                          once, using idempotency 
                          controls where          
                          applicable.             

  FR-EXE-009              The system shall        P0
                          support configured      
                          retry policies for      
                          retryable failures.     

  FR-EXE-010              The system shall move   P0
                          exhausted or            
                          non-retryable failures  
                          to a failed state and   
                          expose diagnostic       
                          information to          
                          authorised users.       

  FR-EXE-011              The system shall        P1
                          support cancellation of 
                          eligible workflow       
                          instances.              

  FR-EXE-012              The system should       P1
                          support time-based      
                          waits and due-date      
                          timers.                 

  FR-EXE-013              The system should       P1
                          support parallel branch 
                          execution and           
                          configurable join       
                          conditions.             

  FR-EXE-014              The system shall        P0
                          preserve workflow and   
                          step execution history. 
  -----------------------------------------------------------------------

### 4.6 Approval and Human-in-the-Loop

  -----------------------------------------------------------------------
  ID                      Requirement             Priority
  ----------------------- ----------------------- -----------------------
  FR-APR-001              A workflow shall be     P0
                          able to create an       
                          approval task assigned  
                          to a user or eligible   
                          role/group.             

  FR-APR-002              An authorised approver  P0
                          shall approve, reject,  
                          or request changes to   
                          an assigned task.       

  FR-APR-003              The system shall        P0
                          validate that the       
                          acting user is an       
                          eligible approver       
                          before accepting a      
                          decision.               

  FR-APR-004              An approval decision    P0
                          shall include actor,    
                          timestamp, decision,    
                          and optional comment.   

  FR-APR-005              A workflow shall remain P0
                          paused at a human       
                          approval step until a   
                          valid decision or       
                          configured timeout      
                          action occurs.          

  FR-APR-006              The system shall notify P0
                          assigned approvers of   
                          pending tasks.          

  FR-APR-007              The system should       P1
                          support reassignment or 
                          delegation subject to   
                          tenant policy.          

  FR-APR-008              The system shall not    P0
                          allow an AI agent to    
                          impersonate an approver 
                          or submit a human       
                          approval decision.      
  -----------------------------------------------------------------------

### 4.7 AI-Assisted Workflow Capabilities

  -----------------------------------------------------------------------
  ID                      Requirement             Priority
  ----------------------- ----------------------- -----------------------
  FR-AI-001               An authorised designer  P1
                          shall be able to submit 
                          a natural-language      
                          description to generate 
                          a workflow draft.       

  FR-AI-002               AI-generated workflow   P1
                          output shall conform to 
                          a versioned,            
                          machine-readable        
                          schema.                 

  FR-AI-003               The system shall        P0
                          validate AI-generated   
                          workflow drafts using   
                          the same deterministic  
                          validator as manually   
                          created drafts.         

  FR-AI-004               AI-generated workflows  P0
                          shall remain            
                          unpublished until an    
                          authorised human        
                          reviews and publishes   
                          them.                   

  FR-AI-005               AI components shall     P0
                          only invoke explicitly  
                          allowlisted tools with  
                          validated arguments and 
                          scoped permissions.     

  FR-AI-006               The system shall record P1
                          AI provider/model       
                          metadata, request       
                          correlation             
                          identifiers, and        
                          relevant processing     
                          outcomes without        
                          unnecessarily storing   
                          sensitive prompts or    
                          secrets.                

  FR-AI-007               The system shall handle P0
                          AI provider timeouts,   
                          rate limits, and        
                          unavailable responses   
                          gracefully.             

  FR-AI-008               The system shall        P0
                          identify AI-generated   
                          content as suggestions  
                          or extracted            
                          information rather than 
                          verified facts.         

  FR-AI-009               The system should       P1
                          provide a RAG-based     
                          assistant that answers  
                          questions using only    
                          documents the           
                          requesting user is      
                          authorised to access.   

  FR-AI-010               The system should       P2
                          support multiple        
                          specialised agents for  
                          bounded tasks such as   
                          planning, document      
                          extraction, and failure 
                          explanation.            

  FR-AI-011               AI output shall never   P0
                          bypass server-side      
                          business rules, access  
                          control, approval       
                          requirements, or        
                          execution safeguards.   
  -----------------------------------------------------------------------

### 4.8 Document Intelligence

  -----------------------------------------------------------------------
  ID                      Requirement             Priority
  ----------------------- ----------------------- -----------------------
  FR-DOC-001              An authorised user      P1
                          shall upload supported  
                          document types subject  
                          to configured size and  
                          content limits.         

  FR-DOC-002              The system shall store  P1
                          documents in private    
                          object storage and      
                          retain metadata in the  
                          database.               

  FR-DOC-003              The system shall scan   P1
                          or validate uploaded    
                          files using configured  
                          security controls       
                          before processing.      

  FR-DOC-004              The AI service shall    P1
                          extract configured      
                          fields from supported   
                          documents and return    
                          structured output with  
                          confidence indicators   
                          where available.        

  FR-DOC-005              The system shall allow  P1
                          authorised users to     
                          review and correct      
                          extracted values before 
                          they are used for       
                          consequential actions.  

  FR-DOC-006              Document retrieval and  P1
                          RAG indexing shall      
                          enforce tenant and      
                          document-level          
                          permissions.            

  FR-DOC-007              The system shall retain P1
                          document access and     
                          processing audit        
                          records.                
  -----------------------------------------------------------------------

### 4.9 Notifications

  -----------------------------------------------------------------------
  ID                      Requirement             Priority
  ----------------------- ----------------------- -----------------------
  FR-NOT-001              The system shall create P0
                          in-app notifications    
                          for relevant workflow   
                          and approval events.    

  FR-NOT-002              The system should       P1
                          support email           
                          notifications through a 
                          configured provider.    

  FR-NOT-003              Users shall be able to  P0
                          view and mark           
                          notifications as read.  

  FR-NOT-004              Notification delivery   P1
                          failures shall be       
                          logged and retried      
                          according to policy.    

  FR-NOT-005              Notification content    P0
                          shall not expose data   
                          to unauthorised         
                          recipients.             
  -----------------------------------------------------------------------

### 4.10 Audit, Search, and Analytics

  -----------------------------------------------------------------------
  ID                      Requirement             Priority
  ----------------------- ----------------------- -----------------------
  FR-AUD-001              The system shall record P0
                          security-relevant and   
                          business-critical       
                          actions in an           
                          append-only audit log.  

  FR-AUD-002              Audit records shall     P0
                          include tenant, actor   
                          or system identity,     
                          action, resource,       
                          timestamp, and          
                          correlation identifier  
                          where applicable.       

  FR-AUD-003              Normal application      P0
                          users shall not be able 
                          to alter or delete      
                          audit records.          

  FR-AUD-004              Authorised users shall  P0
                          view workflow execution 
                          history and step-level  
                          outcomes.               

  FR-ANA-001              The dashboard shall     P1
                          show workflow counts by 
                          status for the          
                          authorised tenant       
                          scope.                  

  FR-ANA-002              The dashboard should    P1
                          show average completion 
                          time, failure rate, and 
                          approval waiting time.  

  FR-ANA-003              The system should       P1
                          support filtering       
                          analytics by date       
                          range, workflow,        
                          department, and status. 

  FR-ANA-004              AI-generated analytics  P2
                          summaries shall         
                          identify the data range 
                          and source metrics      
                          used.                   
  -----------------------------------------------------------------------

------------------------------------------------------------------------

## 5. Business Rules

  -----------------------------------------------------------------------
  ID                                  Rule
  ----------------------------------- -----------------------------------
  BR-001                              Every tenant-owned resource must be
                                      associated with exactly one tenant.

  BR-002                              A user may access a tenant resource
                                      only through an active membership
                                      and sufficient permission.

  BR-003                              Only validated workflow drafts may
                                      be published.

  BR-004                              A published workflow version is
                                      immutable. Changes require a new
                                      version.

  BR-005                              A workflow instance uses the
                                      published version selected at
                                      initiation.

  BR-006                              AI-generated definitions are drafts
                                      and cannot be activated
                                      automatically.

  BR-007                              Approval decisions must be made by
                                      an authorised human identity.

  BR-008                              Workflow state transitions must
                                      follow the defined state machine.

  BR-009                              Re-delivered events must not cause
                                      duplicate non-idempotent business
                                      effects.

  BR-010                              Retried steps must follow
                                      configured retry limits and backoff
                                      policy.

  BR-011                              A terminal workflow state cannot
                                      transition back to an active state
                                      without an explicit administrative
                                      recovery operation.

  BR-012                              Sensitive documents and retrieved
                                      knowledge must respect tenant and
                                      resource permissions.

  BR-013                              An audit record must be created for
                                      publication, approval decisions,
                                      permission changes, and
                                      administrative recovery actions.
  -----------------------------------------------------------------------

------------------------------------------------------------------------

## 6. Workflow Lifecycle and State Model

### 6.1 Workflow Definition States

-   **DRAFT:** Editable, unpublished definition.
-   **VALIDATED:** Draft passed structural and policy validation.
-   **PUBLISHED:** Immutable version available for new instances.
-   **ARCHIVED:** Version is no longer available for new instances but
    remains available for history.

### 6.2 Workflow Instance States

-   **PENDING:** Accepted but not yet executing.
-   **RUNNING:** One or more steps are executing.
-   **WAITING_APPROVAL:** Paused for a human decision.
-   **WAITING_TIMER:** Paused until a configured time or event.
-   **RETRY_SCHEDULED:** A retry has been scheduled.
-   **COMPLETED:** All required paths completed successfully.
-   **FAILED:** Execution ended in a non-recoverable failure or
    exhausted retries.
-   **CANCELLED:** Execution was cancelled through an authorised
    operation.

### 6.3 Step States

-   **PENDING**
-   **READY**
-   **RUNNING**
-   **WAITING**
-   **RETRY_SCHEDULED**
-   **SUCCEEDED**
-   **FAILED**
-   **SKIPPED**
-   **CANCELLED**

All transitions must be performed by the orchestration service using
validated transition rules. Clients must not directly set lifecycle
states.

------------------------------------------------------------------------

## 7. External Interface Requirements

### 7.1 User Interface

The web application shall provide: - Login and organisation selection
where applicable. - Role-appropriate navigation. - Workflow list,
detail, draft editor, and execution views. - Approval inbox and decision
screen. - Employee and organisation administration screens. - Document
upload and review screens. - Notifications and audit-history views. -
Analytics dashboard.

The interface shall display loading, empty, validation,
permission-denied, and failure states clearly.

### 7.2 API Interface

-   APIs shall use HTTPS in deployed environments.
-   API payloads shall use JSON unless a file upload requires multipart
    handling.
-   APIs shall use a consistent error response structure.
-   List endpoints shall support pagination and defined filtering.
-   Mutating requests shall validate input on the server.
-   Long-running operations shall return an operation or resource
    identifier rather than keeping the HTTP request open.
-   APIs shall be documented using OpenAPI.
-   Breaking API changes shall use a versioning strategy.

### 7.3 Message Interface

Asynchronous messages shall: - Include a unique event identifier. -
Include event type and schema version. - Include tenant identifier where
the event is tenant-scoped. - Include correlation and causation
identifiers where available. - Avoid embedding secrets or unnecessary
personal data. - Be validated by consumers. - Be safe to process more
than once.

### 7.4 External Integrations

Potential integrations include: - LLM provider API. - Email delivery
provider. - Object storage. - Identity provider. - Optional document
malware scanning service.

All external integrations must have timeouts, bounded retries, error
handling, and secret management.

------------------------------------------------------------------------

## 8. Non-Functional Requirements

Initial measurable targets are design targets to validate through load
testing, not claims of achieved performance.

### 8.1 Performance

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  NFR-PER-001                         For normal authenticated API reads
                                      under the agreed baseline load, the
                                      system should achieve p95 response
                                      time below 500 ms, excluding
                                      external provider latency and large
                                      file transfers.

  NFR-PER-002                         For normal API writes under the
                                      agreed baseline load, the system
                                      should achieve p95 response time
                                      below 800 ms, excluding
                                      asynchronous downstream completion.

  NFR-PER-003                         Workflow initiation shall
                                      acknowledge a valid request without
                                      waiting for the entire workflow to
                                      complete.

  NFR-PER-004                         Large or long-running tasks shall
                                      execute asynchronously.

  NFR-PER-005                         Performance targets shall be
                                      verified using a documented
                                      workload and repeatable test
                                      environment.
  -----------------------------------------------------------------------

### 8.2 Availability and Reliability

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  NFR-REL-001                         The system shall persist workflow
                                      state before acknowledging critical
                                      state changes.

  NFR-REL-002                         Message consumers shall tolerate
                                      duplicate delivery.

  NFR-REL-003                         Retry policies shall be bounded and
                                      use backoff for transient failures.

  NFR-REL-004                         Failed messages shall be observable
                                      and recoverable through controlled
                                      DLQ operations.

  NFR-REL-005                         Database backup and restore
                                      procedures shall be documented and
                                      tested before production release.

  NFR-REL-006                         The initial release shall document
                                      recovery objectives; production RPO
                                      and RTO must be agreed before
                                      launch.
  -----------------------------------------------------------------------

### 8.3 Security and Privacy

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  NFR-SEC-001                         All deployed network traffic
                                      containing credentials or sensitive
                                      data shall use TLS.

  NFR-SEC-002                         Passwords, if locally managed,
                                      shall be stored using a modern
                                      adaptive password hash and never as
                                      plaintext.

  NFR-SEC-003                         Authorization shall be enforced
                                      server-side for every protected
                                      resource.

  NFR-SEC-004                         Tenant isolation shall be tested at
                                      API, service, database-query, file,
                                      and message-consumer boundaries.

  NFR-SEC-005                         Secrets shall be stored outside
                                      source control and injected through
                                      secure configuration.

  NFR-SEC-006                         Inputs, uploaded files, AI outputs,
                                      and external events shall be
                                      treated as untrusted.

  NFR-SEC-007                         The system shall protect against
                                      common web risks including
                                      injection, broken access control,
                                      CSRF where applicable, SSRF, and
                                      unsafe file handling.

  NFR-SEC-008                         Sensitive information shall be
                                      minimised in logs and telemetry.

  NFR-SEC-009                         Administrative and
                                      security-sensitive actions shall be
                                      auditable.

  NFR-SEC-010                         AI prompts and retrieved documents
                                      shall be protected against
                                      cross-tenant leakage and
                                      prompt-injection-driven
                                      unauthorised actions.
  -----------------------------------------------------------------------

### 8.4 Scalability

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  NFR-SCL-001                         Stateless API services should be
                                      horizontally scalable.

  NFR-SCL-002                         Background workers should be
                                      independently scalable from API
                                      services.

  NFR-SCL-003                         Queue depth, worker throughput, and
                                      processing latency shall be
                                      measurable.

  NFR-SCL-004                         Database indexes and query plans
                                      shall be reviewed for high-volume
                                      tenant-scoped queries.
  -----------------------------------------------------------------------

### 8.5 Maintainability and Testability

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  NFR-MNT-001                         Services shall have documented
                                      responsibilities and API/event
                                      contracts.

  NFR-MNT-002                         Database changes shall be managed
                                      through versioned migrations.

  NFR-MNT-003                         Critical business logic shall have
                                      automated unit tests.

  NFR-MNT-004                         Cross-service behaviour shall have
                                      integration tests.

  NFR-MNT-005                         Critical workflow paths shall have
                                      end-to-end tests.

  NFR-MNT-006                         Code shall follow agreed
                                      formatting, naming, and review
                                      conventions.
  -----------------------------------------------------------------------

### 8.6 Observability

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  NFR-OBS-001                         Services shall emit structured logs
                                      with timestamp, service name,
                                      severity, and correlation
                                      identifier.

  NFR-OBS-002                         The system shall expose health and
                                      readiness information without
                                      leaking secrets.

  NFR-OBS-003                         The system shall collect metrics
                                      for API latency, error rate, queue
                                      depth, worker failures, and
                                      workflow outcomes.

  NFR-OBS-004                         Distributed traces should connect
                                      related requests and asynchronous
                                      operations.

  NFR-OBS-005                         Alerts shall be configurable for
                                      critical failures and sustained
                                      queue backlogs.
  -----------------------------------------------------------------------

### 8.7 Usability and Accessibility

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  NFR-UX-001                          Common user tasks shall have clear
                                      navigation and actionable
                                      validation messages.

  NFR-UX-002                          Workflow status and approval
                                      responsibility shall be visible to
                                      authorised users.

  NFR-UX-003                          The web application should support
                                      keyboard navigation and accessible
                                      labels for key controls.

  NFR-UX-004                          Destructive and consequential
                                      actions shall require confirmation
                                      or an equivalent safeguard.
  -----------------------------------------------------------------------

------------------------------------------------------------------------

## 9. Data Requirements

### 9.1 Core Data Entities

The logical data model is expected to include: - Tenant - User -
TenantMembership - Role - Permission - Department - EmployeeProfile -
WorkflowDefinition - WorkflowVersion - WorkflowNode -
WorkflowTransition - WorkflowInstance - StepExecution -
ExecutionAttempt - ApprovalTask - ApprovalDecision - Document -
DocumentExtraction - Notification - AuditEvent - OutboxEvent -
IntegrationConfiguration

The final physical schema, constraints, indexes, retention rules, and
ownership boundaries will be specified in the Database Design document.

### 9.2 Data Integrity

-   Primary identifiers shall be unique.
-   Foreign-key relationships shall be enforced where appropriate.
-   Tenant identifiers shall be included in tenant-owned data access
    paths.
-   Published workflow versions shall be immutable.
-   State transitions shall be validated.
-   Audit records shall not be editable through ordinary application
    operations.
-   Sensitive values shall be encrypted or tokenised where appropriate.

### 9.3 Retention and Deletion

Retention periods must be configurable or agreed with the organisation's
policy. Deletion of a user or tenant must not silently destroy records
required for audit, legal retention, or workflow integrity. The
implementation shall define anonymisation, archival, and deletion
behaviour before production release.

------------------------------------------------------------------------

## 10. Error Handling and Recovery Requirements

-   Validation errors shall return actionable field-level details
    without exposing internal stack traces.
-   Authentication failures shall not reveal whether a particular
    account exists unless policy explicitly permits it.
-   Transient service failures may be retried with bounded exponential
    backoff and jitter.
-   Non-retryable failures shall be marked and exposed to authorised
    operators.
-   Duplicate events shall be detected using event identifiers and/or
    business idempotency keys.
-   A workflow shall not be marked complete until all required branches
    and steps satisfy the configured completion policy.
-   Manual replay or recovery shall require appropriate permission and
    shall create an audit record.
-   External side effects shall use idempotency keys or compensating
    actions where supported.

------------------------------------------------------------------------

## 11. Acceptance Criteria for Initial Release

The initial release is acceptable when all P0 requirements are
implemented and verified, and the following end-to-end scenarios pass:

1.  An organisation administrator can create a tenant-scoped user and
    assign a role.
2.  A workflow designer can create a draft with sequential steps and a
    conditional branch.
3.  The system rejects an invalid workflow and explains the validation
    errors.
4.  An authorised designer can publish a valid workflow, creating an
    immutable version.
5.  An employee can initiate an instance using valid input.
6.  The orchestration service executes steps and persists state
    transitions.
7.  A workflow can pause for a human approval decision and resume after
    an authorised decision.
8.  A repeated message or request does not create a duplicate business
    effect for an idempotent operation.
9.  A transient step failure follows the configured retry policy and
    reaches a visible terminal or recoverable state.
10. A user from one tenant cannot access another tenant's workflow,
    documents, approvals, or audit records.
11. AI-generated workflow output is schema-validated and cannot be
    published without human authorisation.
12. Critical actions appear in the audit history.
13. Automated tests cover critical business rules and cross-tenant
    access controls.
14. The application can be deployed using documented configuration
    without committing secrets.

P1 and P2 capabilities may be delivered in subsequent releases and shall
not be represented as complete until their own acceptance tests pass.

------------------------------------------------------------------------

## 12. Verification and Traceability

Every requirement shall be linked to: - One or more design components. -
One or more implementation tasks. - One or more test cases. - A
verification status.

Recommended test identifier format: - `UT-*` for unit tests. - `IT-*`
for integration tests. - `E2E-*` for end-to-end tests. - `SEC-*` for
security tests. - `PERF-*` for performance tests.

A requirements traceability matrix shall be maintained during
implementation. A requirement is complete only when its acceptance
evidence is recorded.

------------------------------------------------------------------------

## 13. Risks and Mitigations

  -----------------------------------------------------------------------
  Risk                    Impact                  Mitigation
  ----------------------- ----------------------- -----------------------
  Microservices increase  Slower delivery and     Keep service boundaries
  development and         harder debugging        explicit; begin with a
  operational complexity                          small deployable
                                                  topology and extract
                                                  only where justified.

  AI produces invalid or  Incorrect or            Strict schema,
  unsafe workflow         unauthorised actions    deterministic
  definitions                                     validation, allowlisted
                                                  tools, human
                                                  publication approval.

  Duplicate message       Duplicate business      Idempotency keys,
  delivery                actions                 inbox/outbox patterns,
                                                  unique constraints.

  Cross-tenant data       Critical security       Tenant-scoped access
  leakage                 incident                checks, database
                                                  constraints, isolation
                                                  tests, permission-aware
                                                  retrieval.

  External AI provider    Feature degradation and Timeouts, quotas,
  outage or cost growth   unexpected cost         bounded retries,
                                                  fallback behaviour,
                                                  usage monitoring.

  Workflow definitions    Inconsistent execution  Immutable published
  change during execution                         versions and
                                                  instance-to-version
                                                  binding.

  Long-running workflows  Incomplete or           Durable state
  lose state              duplicated work         persistence, recovery
                                                  workers, reconciliation
                                                  jobs.

  Scope becomes too large Placement preparation   Deliver a testable core
  for a student project   is affected             first; defer P1/P2
                                                  features and protect
                                                  placement study time.
  -----------------------------------------------------------------------

------------------------------------------------------------------------

## 14. Release Scope

### Release 1 -- Core Workflow Platform

-   Tenant-aware authentication and authorization.
-   Organisation and employee management.
-   Workflow drafts, validation, and immutable publication.
-   Sequential and conditional execution.
-   Durable workflow state and execution history.
-   Human approval.
-   Basic notifications.
-   Audit records.
-   Automated tests and local container deployment.

### Release 2 -- Distributed Execution

-   RabbitMQ-based asynchronous execution.
-   Worker scaling.
-   Retry and DLQ operations.
-   Idempotency and outbox/inbox patterns.
-   Timers and parallel branches.
-   Metrics and distributed tracing.

### Release 3 -- AI Capabilities

-   Natural-language workflow draft generation.
-   AI document extraction.
-   RAG-based knowledge assistant.
-   Constrained multi-agent orchestration.
-   AI failure explanations and analytics summaries.

### Release 4 -- Production Hardening

-   Advanced policy controls.
-   Backup and restore drills.
-   Performance and security testing.
-   Cloud deployment and operational alerts.
-   Tenant lifecycle and retention controls.

------------------------------------------------------------------------

## 15. Approval and Change Control

This document is a baseline draft. Requirements may change after
architecture review, threat modelling, prototype testing, or project
feasibility assessment.

Changes shall: 1. Identify the affected requirement IDs. 2. Explain the
reason and impact. 3. Update related architecture, data, API, and test
documents. 4. Record the new document version and review date.

**End of Document**
