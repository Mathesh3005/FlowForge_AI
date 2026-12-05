# System Architecture

## Current state

FlowForge AI is a multi-part repository with `backend/`, `frontend/`, `ai-service/`, `infrastructure/`, and `scripts/`. The backend is a Java 21, Spring Boot 4.2.0 modular-monolith application using Spring MVC, Spring Security, Spring Data JPA, PostgreSQL, and Flyway. Identity, tenant, membership, tenant-scoped RBAC, and employee directory operations are implemented; workflow execution and AI service integrations remain pending.

## Target direction

Keep the core enterprise workflow platform in a modular monolith with explicit module boundaries and tenant-scoped data access. AI capabilities (LLM integration, agents, RAG, embeddings, natural-language workflow creation, document extraction, and optimization) are explicitly deferred. Do not treat database structures as implemented services.

## Request and persistence flow

HTTP requests pass through Spring Security, MVC validation, controller DTOs, services, tenant-scoped repositories, and PostgreSQL. Identity authentication uses an HTTP session and CSRF tokens. Tenant authorization checks active membership and database-backed permissions; employee/role/membership operations remain scoped to the tenant route. Flyway owns schema evolution; Hibernate validates rather than creates or updates the schema. Central API exception handlers provide consistent error responses.

## Operational constraints

Database credentials are supplied through environment-backed properties. The exposed Actuator endpoints are limited to health and info. Deployment-specific TLS, secure cookies, secrets management, observability, and infrastructure configuration remain deployment work.
