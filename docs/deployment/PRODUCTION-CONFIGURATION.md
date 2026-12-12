# Production configuration and secrets

## Production is not the local Compose profile

Use a provider-neutral orchestrator or a hardened, operator-managed host that can inject secrets, mount CA material, apply resource limits, isolate private services, and perform controlled rollouts. `compose.yaml` intentionally activates Spring's `local` profile, disables Flyway in the app process, disables registration and external AI processing, uses HTTP and `sslmode=disable`, and runs the development mock. It is not a production template.

Activate production explicitly with `SPRING_PROFILES_ACTIVE=prod`. The current `prod` profile forces secure session cookies, defaults Flyway off, requires PostgreSQL `sslmode=verify-full` and a non-privileged role, requires HTTPS for AI transport, enforces TLS for SMTP, enables graceful shutdown and structured console logging, and sets bounded Hikari/Tomcat defaults. Startup validators deliberately fail when security-critical configuration is missing or unsafe. Do not remove or bypass those validators to simplify deployment.

## Backend runtime variables

| Variable | Requirement / purpose |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | Required: `prod`. |
| `DB_URL` | Required PostgreSQL JDBC URL with `sslmode=verify-full`; configure `sslrootcert` to a mounted trusted CA and ensure the server certificate matches the hostname. |
| `DB_USERNAME` / `DB_PASSWORD` | Required runtime role, normally `flowforge_app`; not a superuser or migration role. Supply password only through the secret facility. |
| `DB_MIGRATION_USERNAME` / `DB_MIGRATION_PASSWORD` | Migration-job-only role/secret, normally `flowforge_migrator`; never give these credentials to backend runtime instances. |
| `LOGIN_THROTTLE_HASH_SECRET` | Required high-entropy secret, at least 32 UTF-8 bytes and accepted by the production validator. Do not reuse the database or AI secret. |
| `HTTPS_TERMINATION` | Required: `direct` when Spring terminates TLS itself, or `proxy` when a correctly trusted reverse proxy terminates TLS. |
| `SERVER_SSL_ENABLED` | For direct TLS, set `true` and supply certificate/key material through secure mounts or the supported keystore mechanism. Never bake private keys into an image. |
| `SERVER_FORWARD_HEADERS_STRATEGY` | For proxy TLS, set `native`; direct TLS does not rely on forwarded headers. |
| `SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES` | For proxy TLS, set a narrow, reviewed regex matching only the actual proxy's source addresses. Wildcards and trust of arbitrary client sources are forbidden. |
| `FLOWFORGE_EMAIL_VERIFICATION_URL` | HTTPS URL of the public verification page. Keep registration disabled until the URL is correct and verified. |
| `AI_SERVICE_BASE_URL` / `AI_SERVICE_SHARED_SECRET` | Required HTTPS URL and independent, high-entropy bearer secret for the private FastAPI service. Rotate the shared credential deliberately. |
| `FLOWFORGE_REGISTRATION_ENABLED` | Keep `false` until HTTPS verification and authenticated SMTP are confirmed. |
| `FLOWFORGE_AI_DATA_PROCESSING_ENABLED` | Keep `false` until privacy, provider terms, user consent, retention, and outbound data controls are approved. |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD` | Configure authenticated production SMTP only in the secret store. |
| `MAIL_SMTP_AUTH` | Set `true` when registration is enabled. |
| `MAIL_SMTP_STARTTLS`, `MAIL_SMTP_STARTTLS_REQUIRED` | Set both `true` for SMTP submission with mandatory STARTTLS; alternatively configure SMTPS with the matching TLS properties. The prod validator requires encrypted SMTP transport. |
| `DB_POOL_MAXIMUM_SIZE`, `DB_POOL_MINIMUM_IDLE` | Defaults are 10 and 2. Size the pool with the database connection budget and replica count, not per-container intuition alone. |
| `DB_POOL_CONNECTION_TIMEOUT_MS`, `DB_POOL_VALIDATION_TIMEOUT_MS`, `DB_POOL_IDLE_TIMEOUT_MS`, `DB_POOL_MAX_LIFETIME_MS` | Defaults are 5000, 2000, 600000, and 1800000 ms. Tune against provider limits and observed workload. |
| `SERVER_MAX_CONNECTIONS`, `SERVER_THREADS_MAX`, `SERVER_ACCEPT_COUNT` | Defaults are 8192, 100, and 100. Verify against memory, expected concurrency, and ingress limits. |
| `AI_SERVICE_CONNECT_TIMEOUT_MS`, `AI_SERVICE_READ_TIMEOUT_MS`, `AI_SERVICE_MAX_RESPONSE_BYTES` | Defaults are 2000 ms, 40000 ms, and 262144 bytes. Preserve bounded timeouts and output limits. |

The production backend's database `ApplicationRunner` verifies that the connected role is not superuser/createdb/createrole/replication/BYPASSRLS and that the current PostgreSQL connection is encrypted. It rejects JDBC URLs that do not explicitly use `sslmode=verify-full`.

## Database roles and storage

Use a dedicated production database on a supported PostgreSQL 18 minor release (the local verification image is pinned to 18.3). Keep the database on private networking, enforce TLS with certificate verification, persistent managed storage, encryption at rest, capacity alerts, and point-in-time recovery where available. Do not use the local PostgreSQL container's admin account for the application.

Create distinct non-superuser `flowforge_migrator` and `flowforge_app` roles. The migration role owns the schema and performs reviewed DDL; the runtime role gets only `CONNECT`, schema `USAGE`, and required `SELECT`/`INSERT`/`UPDATE`/`DELETE` and sequence privileges. Apply default table and sequence privileges for objects created by the migration role. Do not grant `CREATE`, `CREATEROLE`, `CREATEDB`, `REPLICATION`, `BYPASSRLS`, or superuser to the runtime role. Store each password independently in the production secret facility.

The SQL initialization file in `infrastructure/postgres/init/` is for the disposable local Compose database only. It is executed only when the official image initializes a new empty volume; it is not a production database provisioning or role-rotation mechanism.

## FastAPI service

Configure `APP_ENV=production`, `HOST=0.0.0.0` inside its private container network, `PORT=8001`, a supported provider (`AI_PROVIDER=gemini` for the currently supported structured workflow output), `GEMINI_API_KEY`, and `AI_SERVICE_SHARED_SECRET`. Configure `GEMINI_MODEL`, `GEMINI_TIMEOUT_SECONDS`, `MAX_REQUEST_BODY_BYTES`, and `LOG_LEVEL` only within validated limits. `OPENAI_API_KEY` is an optional secret for provider integrations, but the current readiness check rejects OpenAI for workflow use because structured workflow output is not implemented for that provider. Keep the service off public ingress. Production configuration rejects the mock provider, loopback-only bind, missing provider credentials, missing/placeholder shared secret, and unsupported provider readiness.

The provided Uvicorn command uses two workers, no reload, bounded keep-alive, and graceful shutdown. Spring rejects non-HTTPS production AI URLs; terminate TLS at an authenticated internal proxy/service boundary or implement the equivalent secured TLS listener before enabling production AI calls. The local Compose stack intentionally uses HTTP only inside a private local bridge and a development-only mock.

FastAPI `/health/live` is liveness; `/health/ready` returns `503` until service authentication, provider configuration, and workflow services are ready. Health endpoints expose only status and remain on private networks. Existing request-size, timeout, response-size, correlation-ID, sanitized-error, and bearer-auth behavior must be retained.

## Frontend build-time configuration

Serve the static build from the same HTTPS origin as `/api`. Do not put database, mail, login-throttle, AI-provider, or internal shared secrets into `VITE_*` variables, JavaScript bundles, or browser storage. A public API base URL may be used only if it contains no credential and has an explicit, reviewed CORS/authentication design; same-origin `/api` is preferred. The Vite development proxy is not a production reverse proxy.

## Secret handling and safe startup

- `.env.example` contains placeholders only and is for local Compose. Never copy it unchanged into production.
- Do not commit `.env`, private keys, provider API keys, SMTP credentials, database passwords, or generated local secrets. Images and Docker build arguments must not contain secrets.
- Inject credentials at runtime using an approved secret manager/orchestrator facility. Do not echo them, print complete process environments, or include them in support bundles.
- The Compose `.env` is ignored by Git and excluded from image contexts; it is still plaintext on the local operator's filesystem and is not a production secret store.
- Keep production AI provider egress constrained to approved hosts. Never send real personal, employee, customer, confidential, or regulated data to a free-tier model provider.
- Production session and login-throttle validators reject unsafe cookie/TLS/proxy or missing/weak throttle-secret configurations. SMTP and AI transport validators fail closed. Keep registration disabled until an HTTPS verification URL and TLS-authenticated SMTP have been tested end-to-end.

## Connection and request limits

Begin with the prod-profile pool and Tomcat defaults above, plus the 2s AI connect timeout, 40s AI read timeout, and response size cap. Configure ingress request body limits no higher than the application's request-body limit unless reviewed. Bound AI provider deadlines, retries, worker/process counts, CPU, memory, and file descriptors in the chosen orchestrator. Validate pool budget as `replicas × maximum pool size + migration/monitoring/admin reserve` against PostgreSQL connection capacity.