# Monitoring and operations

## Health and readiness

| Service | Probe | Meaning / access |
| --- | --- | --- |
| Backend | `/actuator/health/liveness` | Spring liveness state only; no external dependency check. |
| Backend | `/actuator/health/readiness` | Spring readiness state plus database and AI service health indicators; a failed DB or configured AI dependency prevents readiness. |
| FastAPI | `/health/live` | Process liveness; deliberately independent of provider readiness. |
| FastAPI | `/health/ready` | `200` only when internal service authentication, supported provider credentials, and required workflow service objects are ready; otherwise `503`. |
| Frontend | `/healthz` | Nginx static container responds with `200`; this does not prove browser/API functionality. |
| PostgreSQL | `pg_isready` | Accepting local DB connections; it does not prove application role grants or schema readiness. |

Compose uses these probes with startup grace and bounded retries. Backend Actuator exposes only `health,info`, hides details, and defines liveness/readiness groups. The local frontend does not proxy Actuator publicly; real ingress must keep management paths private or restrict access to an authenticated operations network. The AI health endpoints expose only status and should remain private.

## Logs and correlation

The production Spring profile emits structured console logs in Logstash format. The backend correlation filter normalizes/creates a bounded request correlation ID, places it in the logging context, and returns it in the response. FastAPI logs structured JSON to stdout and preserves correlation IDs; expected upstream failures use sanitized error responses. Nginx's access log omits query strings, user-agent, and referer. Do not add tokens, cookies, passwords, API keys, prompt bodies, email addresses, or workflow/customer content to logs.

Collect stdout/stderr centrally using the chosen host/orchestrator log collector. Restrict log access and retention, redact sensitive fields, alert on repeated failures, and correlate backend/AI requests using the correlation ID. Container-local logs are ephemeral and are not an audit archive.

## Metrics and alerts

Only health and info are exposed by default; no public metrics endpoint, metrics exporter, dashboard, alert sink, or central monitoring configuration is bundled. Useful protected/internal telemetry to add at the chosen platform includes:

- JVM heap/GC, process restarts, CPU/memory, thread saturation, HTTP request rate/latency/error rate, Tomcat connection/queue pressure, and Hikari active/idle/pending connections/timeouts.
- PostgreSQL connection saturation, CPU/memory/storage growth, transaction/lock/deadlock rates, slow queries, replication/PITR lag, backup freshness/failure, and TLS/auth failures.
- FastAPI request latency/rate/error class, provider timeout/availability, readiness state, worker restarts, CPU/memory, and rate-limited provider failures; never retain raw prompt/response payloads for metrics.
- Frontend/edge availability, `/api` upstream health/latency, TLS expiry, 4xx/5xx rates, request-size rejections, and cache behavior.

Recommended alerts: sustained readiness failure, crash loops/restart spikes, elevated API p95/p99 latency or 5xx, AI timeout/error spikes, Hikari pool exhaustion, PostgreSQL connection/storage exhaustion, backup age beyond the configured objective, restore drill failure, certificate/secret expiry, and resource throttling. Set thresholds from measured service objectives, not arbitrary defaults. Keep metrics and management endpoints off public ingress.

## Reliability behavior

The backend and AI containers handle SIGTERM and have bounded graceful shutdown. Compose uses `unless-stopped` for long-running local services and `no` for the one-shot migrator. Startup ordering waits for DB/AI health and successful migration; a dependency recovery does not guarantee every application request succeeds, so clients and operators still need bounded retries and clear failure handling. Do not blindly retry non-idempotent workflow execution requests.

Compose sets explicit CPU, memory, and PID caps and uses read-only root filesystems with `/tmp` tmpfs for app/Nginx scratch. Size production resources and replicas by load tests. Review connection pool limits across the whole replica fleet. Spring-to-AI connect/read timeout and response-size limits are configurable; preserve cancellation, sanitized errors, quotas, and backpressure.

## Operations checklist

- Confirm liveness and readiness separately; never use readiness failure as a reason to restart a healthy process indefinitely.
- Check recent release, migration status, dependency health, resource pressure, and sanitized correlated logs before rollback.
- Keep production secrets out of diagnostic bundles and avoid `docker compose config` rendered output when secrets are set.
- Verify backup freshness and schedule isolated restore drills; record actual RPO/RTO evidence.
- On incident, preserve database and logs, avoid destructive cleanup, and use forward-fix/recovery procedures.
- Production log aggregation, metrics, dashboards, paging, ownership, and alert thresholds remain provider/operator configuration not supplied by this repository.