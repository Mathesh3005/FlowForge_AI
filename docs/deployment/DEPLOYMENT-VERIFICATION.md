# Deployment verification record

## Status definitions

- **Implemented**: configuration or code is present in the repository.
- **Locally tested**: behavior was exercised against the local process/Compose stack.
- **Build verified**: the exact relevant image or package build completed successfully.
- **Integration tested**: actual participating services were run together and the stated flow passed.
- **Partially tested**: some behavior passed, while specific checks remain unverified.
- **Incomplete**: a related suite did not pass completely or still has an unresolved environment-dependent case.
- **Not tested**: not run, blocked, or only documented; no success is implied.
- **Requires real production infrastructure**: depends on a chosen host/provider, certificate, secret store, monitoring system, or production data/recovery service that is intentionally absent.

## Execution record

Evidence below was captured on 2026-12-12. The Compose stack remains running; the original `flowforge_ai` database received read-only inventory and backup operations, while a separate recovery database was restored, verified, and removed. The original named volume remains mounted; persistence across a container restart was not tested. The local `.env` is present; its secret values were not read or logged. Integration tests used isolated Testcontainers databases and local mock/fake AI providers; no live Gemini/OpenAI calls were made. Earlier Compose configuration/build checks used process-local synthetic placeholders, and the newly built images were not redeployed. Docker Engine 29.9.3 is reachable. The completed backup/restore drill was local and database-level, not a production or application-cutover test.

| Check | Status | Evidence / limitation |
| --- | --- | --- |
| Dockerfile syntax and image builds (backend, frontend, AI) | Build verified | `docker compose --file compose.yaml build --pull` built backend, migrate, AI, and frontend images; exit 0. The backend Dockerfile packages with tests skipped; Maven emitted non-fatal 401 metadata warnings. |
| Compose rendered configuration | Locally tested | `docker compose --file compose.yaml config --quiet` exited 0 with process-local synthetic values; secret values were not logged. |
| Container startup and service health | Locally tested | Existing PostgreSQL, backend, AI, and frontend containers all reported healthy; no containers were restarted. |
| PostgreSQL readiness and persistent volume | Partially tested | `pg_isready` accepted connections and the latest Flyway row was `16|true`; original volume `flowforge-ai_postgres-data` remained mounted during the backup/restore drill. Persistence across a container restart was not tested. |
| V1–V16 Flyway migration execution/status | Locally tested | `WorkflowInstanceIntegrationTest` validated/applied all 16 migrations; current local DB reports successful version 16. No migration files were changed. |
| Backend liveness/readiness and CSRF/auth smoke | Locally tested | Frontend root, `/healthz`, and `/api/v1/auth/csrf` returned 200; backend readiness returned `UP`. No authenticated browser journey was run. |
| Spring-to-FastAPI feature calls | Integration tested | `WorkflowAiDevelopmentMockHttpIntegrationTest` passed (1 test), exercising workflow generation, assistant, failure explanation, optimization, and the internal text-generation endpoint against local FastAPI; all five requests shared the propagated correlation ID. `WorkflowAiServiceHttpIntegrationTest` passed (5 tests), covering draft creation, unauthorized credentials, timeout, provider unavailability, and malformed-response sanitization. No live provider API was called. |
| AI container database/workflow boundary | Partially tested | The running AI container uses `AI_PROVIDER=mock`, has no database credentials or provider API keys, no mounts, a read-only root filesystem, and all capabilities dropped. PostgreSQL TCP is reachable on the shared internal network and requests SASL authentication; no authenticated session was established. FastAPI exposes only authenticated inference endpoints, and the Spring integration confirms generated workflows remain `DRAFT`; network-level isolation from PostgreSQL is not configured. |
| Frontend `/healthz`, SPA fallback, and `/api` routing | Locally tested | Root, `/healthz`, and CSRF through `/api` returned 200; a synthetic deep link returned 200 with the SPA app shell. |
| Backend test suite | Incomplete | Focused `WorkflowInstanceIntegrationTest`: 25 passed. Earlier full Maven run: 194 tests, 193 passed; its Playwright test failed because Chromium was not installed. |
| AI pytest suite | Locally tested | Earlier full run: 124 passed. Current focused `tests/test_development_mock.py`: 5 passed in 0.20s, covering the four structured features and text generation. |
| Frontend lint, typecheck, unit tests, and production build | Build verified | `npm run lint`, `npm run typecheck`, `npm test` (85 tests), and `npm run build` passed. Vite warned that the 768.92 kB JS chunk exceeds its 500 kB advisory threshold. |
| PostgreSQL backup and isolated restore | Integration tested | Created Git-ignored custom archive `.local-backups/flowforge-20261212T142953Z.dump` (92,724 bytes); `pg_restore --list` passed. Restored to `flowforge_recovery_20261212_drill1`, then matched all 26 public table counts, 126 relation objects, 100 indexes, 303 validated constraints, 2 routines, 2 triggers, and 16 successful Flyway rows/checksums. All other application tables were empty; the 21 `permissions` rows matched by a non-revealing fingerprint. Removed only the temporary recovery database after verification; original database and volume were preserved. See `BACKUP-AND-RECOVERY.md`. |
| Production HTTPS, proxy spoofing, provider security, monitoring, backups/PITR, recovery RPO/RTO | Requires real production infrastructure | No domain/certificate, provider, production data, or monitoring service is configured. |

## Reproducible local checks

From the repository root with a local `.env` filled with non-production test values:

```powershell
docker compose config --quiet
docker compose build --pull
docker compose up --build --detach
docker compose ps
Invoke-WebRequest http://127.0.0.1:8088/healthz
Invoke-WebRequest http://127.0.0.1:8088/api/v1/auth/csrf
docker compose exec postgres pg_isready -U flowforge_admin -d flowforge_ai
```

Run the existing automated suites using their project wrappers/package scripts. Record actual exit codes/output and distinguish unit tests from Testcontainers/live integration tests. Do not send live external AI requests; use the local mock provider. To verify persistence, create only synthetic local test data, restart the PostgreSQL container without removing its volume, and verify that data remains. To exercise backups, use `BACKUP-AND-RECOVERY.md` and note whether only archive parsing or a full isolated restore was completed.

## Production acceptance gates

Do not call Phase 7.6 operationally production-ready until real infrastructure demonstrates: HTTPS/TLS and trusted forwarded-header handling, verified PostgreSQL TLS and dedicated roles, controlled serialized Flyway migration, secret injection/rotation, registration/email verification, protected health/metrics, private AI boundary, image digest scanning, alert delivery, persistent encrypted storage, successful off-site backup restore, and measured RPO/RTO. Those checks cannot be inferred from local Compose or repository tests.