# FlowForge AI deployment guide

## Status and scope

This guide describes the checked-in local Compose implementation and a provider-neutral production release procedure. Compose is a development/verification stack, **not a production deployment**: its HTTP listener, local-only credentials, disabled secure cookies, disabled registration, disabled workflow dispatch, local PostgreSQL volume, and mock AI provider are deliberate. The verification report at the end of Phase 7.6 records what was actually tested; image files or documentation alone are not evidence of a successful deployment.

No public deployment, paid service, live AI provider request, or production secret is required for these steps. No domain name or TLS certificate is assumed.

## Architecture

```text
Local browser
    | http://127.0.0.1:8088 (local only)
    v
Frontend Nginx (SPA fallback, /api proxy)
    | private Compose network
    +--> Spring Boot backend --> PostgreSQL 18 (persistent named volume)
    |                |
    |                +----------> FastAPI AI service (development mock by default)
    +--> no other public service ports
```

The production target is a single HTTPS origin at a real TLS-terminating edge, static React assets plus `/api` routing to Spring, and private Spring-to-PostgreSQL/FastAPI connections. The backend remains authoritative for authentication, authorization, tenant isolation, workflow validation, execution, and persistence. FastAPI is an internal AI orchestrator only.

## Local Compose quick start (PowerShell)

Prerequisites: Docker Engine/Desktop with the Compose plugin, Git checkout, and available local port `8088`. From `D:\Projects\FlowForge-AI`:

```powershell
Copy-Item .env.example .env
```

Edit `.env` locally and replace every `replace-*` placeholder with different, sufficiently random local-only values. Keep `.env` out of source control and do not send its values in logs or support requests. The default `AI_PROVIDER=mock` does not call an external provider and needs no API key.

```powershell
docker compose config --quiet
docker compose up --build --detach
docker compose ps
```

The one-shot `migrate` service waits for PostgreSQL, validates and applies migrations using `flowforge_migrator`, then exits. The backend waits for migration success and healthy PostgreSQL/FastAPI. The frontend is published only on `127.0.0.1`; PostgreSQL, backend, and AI ports are not host-published.

The local backend uses `local`, `sslmode=disable`, `SESSION_COOKIE_SECURE=false`, disabled registration, disabled external AI processing, and disabled workflow dispatch. Never change those local values and mistake the result for production readiness.

## Verify the local stack

```powershell
docker compose ps
Invoke-WebRequest http://127.0.0.1:8088/healthz
Invoke-WebRequest http://127.0.0.1:8088/api/v1/auth/csrf
docker compose exec postgres pg_isready -U flowforge_admin -d flowforge_ai
docker compose logs --tail 100 backend ai-service migrate
```

Use the actual `POSTGRES_ADMIN_USER` and `POSTGRES_DB` values from the local `.env` if changed. The CSRF request should return the application's CSRF response; do not treat it as an authentication or authorization test. Run the dedicated automated tests and report their exact output separately.

## Stop, restart, and retain data

```powershell
docker compose stop
docker compose start
docker compose down
```

`down` removes containers and networks but retains the named `postgres-data` volume. **Do not use `docker compose down --volumes`** on a database with data to preserve. Back up before changing Compose project names, volume mappings, database major versions, or migration state. To rebuild updated images and recreate services without removing the volume:

```powershell
docker compose up --build --detach
```

## Provider-neutral production release order

Before a real release, select an operator-managed host, database, TLS edge, trusted proxy addresses, secret store, monitoring destination, retention policy, and target RPO/RTO. Then follow `DATABASE-MIGRATIONS.md` exactly:

1. Verify PostgreSQL reachability, certificate identity, database version, and both least-privilege roles.
2. Run the reviewed, one-shot Flyway migration image as `flowforge_migrator` with `SPRING_PROFILES_ACTIVE=prod`, TLS `sslmode=verify-full`, and `SPRING_FLYWAY_ENABLED=true`.
3. Confirm Flyway validation and migration status; stop on any validation or migration error.
4. Roll out the backend with `SPRING_PROFILES_ACTIVE=prod`, Flyway disabled, and only the runtime role.
5. Start/verify FastAPI privately with production provider credentials, internal authentication, and HTTPS on the Spring-to-AI boundary.
6. Publish the React build behind the HTTPS edge; route the same-origin `/api/` path to Spring.
7. Perform health, auth/CSRF, routing, AI isolation, persistence, observability, and recovery smoke checks before accepting traffic.

These are required operational steps, not evidence that a provider-specific deployment exists. Do not rely on application-image rollback to reverse schema changes; use forward fixes or a verified database recovery plan.

## Release controls

- Keep production secrets in an approved secret manager or orchestrator secret facility, never a committed `.env`, image layer, build argument, browser variable, or log.
- Keep registration disabled until the public verification URL is HTTPS and authenticated SMTP with required TLS has been tested end-to-end.
- Keep AI processing disabled until data classification, provider terms, user consent, retention, and outbound controls are approved. Do not send personal, employee, customer, confidential, or regulated data to a free-tier provider.
- Restrict the production ingress to the frontend edge. Do not expose PostgreSQL or FastAPI; do not publish Spring directly unless the security architecture explicitly requires it.
- Complete a restore drill and define alert ownership before production traffic. RPO/RTO are chosen targets, not verified guarantees.

## Phase 7.6 verification status

See `DEPLOYMENT-VERIFICATION.md` for the execution record, including checks that were not possible in the local environment. A local Compose success is not a public or production deployment.
