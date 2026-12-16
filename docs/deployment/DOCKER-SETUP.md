# Docker and Compose setup

## What is provided

`compose.yaml` is for local development and deployment verification only; it is deliberately not a production manifest. Its services are PostgreSQL, a one-shot Flyway migrator, Spring Boot, FastAPI, and the React static frontend. Only Nginx is published, bound to loopback by default (`127.0.0.1:8088`). PostgreSQL uses a named persistent volume and is not host-published. Spring Boot has no host-published port and joins `frontend-api`, `database`, and `backend-ai`; because `frontend-api` is a regular bridge network, the backend has outbound connectivity through it and is not internal-network-only. FastAPI is not host-published and joins only the internal `backend-ai` network. The frontend joins only `frontend-api` and routes `/api/` to Spring on the same origin.

### Compose network membership

| Service | Compose networks |
|---|---|
| `frontend` | `frontend-api` |
| `backend` | `frontend-api`, `database`, `backend-ai` |
| `postgres` | `database` |
| `migrate` | `database` |
| `ai-service` | `backend-ai` |

`database` and `backend-ai` are internal networks. Thus the frontend has no direct shared-network path to PostgreSQL or AI, and PostgreSQL and AI do not share a network. The backend can reach PostgreSQL and AI through their dedicated networks. The AI service has no external egress on this Compose topology; Compose defaults it to the mock provider. The frontend is the only host-published service; backend, PostgreSQL, and AI have no host port mappings.

The Compose stack defaults FastAPI to the local deterministic mock provider, external AI processing and workflow dispatch are disabled in Spring, and registration is disabled. Local database TLS is disabled by design. Do not turn this configuration into a production deployment by merely changing `.env` values.

## Pinned image bases

| Component | Build/runtime base | Purpose |
| --- | --- | --- |
| Backend | `maven:3.10.2-eclipse-temurin-21`; `eclipse-temurin:21.0.8_9-jre-alpine-3.22` | Maven package stage; Java 21 JRE runtime |
| Frontend | `node:22.20.0-alpine3.22`; `nginx:1.28.0-alpine3.21` | Vite build stage; non-root Nginx static/proxy runtime |
| AI service | `python:3.12.12-slim-bookworm` | Wheel build and minimal Python runtime |
| PostgreSQL | `postgres:18.3-alpine3.22` | Local database; persistent data at `/var/lib/postgresql` |

Tags pin major/minor/patch and OS variants where the upstream tag supports it. For a real supply-chain policy, resolve and pin reviewed multi-architecture image digests, automate CVE scanning, and update versions on a defined patch cadence; no image digest or scan attestation is claimed here.

## Build and start

From the repository root, copy `.env.example` to `.env`, replace the local-only placeholders, then:

```powershell
docker compose config --quiet
docker compose build --pull
docker compose up --detach
docker compose ps
```

Build contexts exclude `.env` files, tests, local dependencies, caches, Git metadata, and generated outputs via each component's `.dockerignore`. Runtime images use non-root users, no development reload, explicit health checks, read-only root filesystems where supported, dropped capabilities, and resource limits. The backend image includes only the packaged executable JAR; the frontend image includes compiled static assets and Nginx. Health checks are local container checks, not an external availability monitor.

Compose first creates database roles on an empty data directory. `flowforge_migrator` owns schema changes; `flowforge_app` receives data-operation grants and is used by the backend. The backend has Flyway disabled; Compose starts the migration service once and waits for it to complete successfully.

## Common commands

```powershell
docker compose config --quiet
docker compose build --pull
docker compose up --build --detach
docker compose ps
docker compose logs --follow --tail 100
docker compose restart backend
docker compose stop
docker compose start
docker compose down
```

Use `docker compose down` only when removing local containers/networks is intended; it retains `postgres-data`. Never add `--volumes` for data that must remain.

## Ports and exposure

- Local web entry: `http://127.0.0.1:8088` (configure `FRONTEND_PORT` as needed).
- Backend: internal container port `8080`, no host mapping.
- AI service: internal container port `8001`, no host mapping.
- PostgreSQL: internal container port `5432`, no host mapping.

Local HTTP is not encrypted. Do not publish this port to the LAN or internet. A production TLS edge, certificates, DNS, access restrictions, forwarded-header trust configuration, private networking, and monitoring are external prerequisites documented in `NETWORKING-AND-SECURITY.md` and `PRODUCTION-CONFIGURATION.md`.

## Troubleshooting without data loss

1. Inspect health and logs: `docker compose ps` and `docker compose logs --tail 200 <service>`.
2. Validate Compose substitutions: `docker compose config --quiet` (avoid printing full rendered output where secret values may appear).
3. Check database readiness: `docker compose exec postgres pg_isready -U flowforge_admin -d flowforge_ai` (replace with local values if changed).
4. If migrations fail, stop the backend and inspect the Flyway error and schema history; do not delete the database or volume.
5. For a database version change, create and restore-test a backup and follow the database vendor's supported upgrade procedure; changing an image tag is not a major-version upgrade plan.

Do not use `docker compose down --volumes`, volume pruning, destructive SQL, or database recreation as a troubleshooting shortcut.
