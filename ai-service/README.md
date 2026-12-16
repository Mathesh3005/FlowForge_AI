# FlowForge AI Service

The AI service is an internal Python service for provider orchestration. It does not authenticate end users, identify tenants, authorize workflow actions, access PostgreSQL, or persist/publish/execute workflows. Spring Boot remains authoritative for sessions, tenant membership, permissions, workflow validation and persistence, execution, and approvals; its implemented workflow AI routes enforce those controls before calling FastAPI.

The service provides authenticated internal operations for workflow-definition candidates, workflow assistance, failure explanations, and optimization analysis, as well as generic text generation. It returns provider output; Spring Boot decides whether and how to validate or use it. It does not itself persist drafts, publish or execute workflows, or make workflow decisions.

## Architecture

- Python 3.12 or newer; the current Windows environment has Python 3.14 available.
- FastAPI and Pydantic v2 for HTTP APIs and validation.
- Pydantic Settings for environment-based configuration.
- The official Google Gen AI Python SDK with the Gemini Developer API as the default provider; OpenAI remains an optional, explicit opt-in. Providers implement the existing `LLMProvider` interface.
- Uvicorn for local serving; pytest and HTTPX for tests.
- `app/api/routes/health.py` exposes liveness and readiness. Every route under `/internal/v1` requires the shared service credential; health routes remain separate.
- The service has no database connection and no authority to make workflow decisions.

## Docker Compose setup

The repository-root `compose.yaml` builds `ai-service` from `ai-service/Dockerfile`. The multi-stage image uses Python 3.12.12, runs as a non-root user, exposes container port `8001`, and checks readiness at `/health/ready`. Compose does not publish that port to the host; Spring Boot reaches the service at `http://ai-service:8001` on `backend-ai`.

In Compose, `ai-service` joins only the `backend-ai` network, which is marked `internal: true`; Spring Boot also joins that network. The AI container therefore has no outbound provider egress in this topology. Compose sets `AI_PROVIDER` to `mock` by default, so the local deterministic provider works; Gemini/OpenAI calls cannot reach their remote APIs on the isolated Compose network. Do not infer the standalone Python default (`gemini`) from the Compose override.

## Set up

From `ai-service` in PowerShell, create and activate a local virtual environment using Python 3.12+ (Python 3.14 is available in this repository's development environment):

```powershell
py -3.14 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install -e ".[dev]"
```

If the execution policy does not allow activation, call the virtual-environment interpreter directly:

```powershell
.\.venv\Scripts\python.exe -m pip install -e ".[dev]"
```

No packages are installed globally. `.venv`, `.env`, bytecode, and test/build artifacts are ignored by `ai-service/.gitignore`.

## Environment configuration

Copy `.env.example` to `.env` and set values locally (PowerShell: `Copy-Item .env.example .env`). `.env.example` contains blank secret placeholders only; never commit `.env` or put real credentials in source control.

| Setting | Required for readiness | Default / notes |
|---|---:|---|
| `APP_NAME` | No | `FlowForge AI Service` |
| `APP_ENV` | No | `development`; allowed values are `development`, `test`, and `production` |
| `HOST` | No | `127.0.0.1` |
| `PORT` | No | `8001`; range is 1–65535 |
| `MAX_REQUEST_BODY_BYTES` | No | `262144` (256 KiB); range is 1 byte–1 MiB |
| `AI_PROVIDER` | No | `gemini` by default; `openai` must be explicitly selected, and there is no provider fallback |
| `GEMINI_API_KEY` | Yes when `AI_PROVIDER=gemini` | Gemini Developer API key; not needed to start validation mode or run tests |
| `GEMINI_MODEL` | No | `gemini-3.5-flash-lite`; allowlisted free-tier choices are `gemini-3.5-flash-lite` and `gemini-3.1-flash-lite` |
| `GEMINI_TIMEOUT_SECONDS` | No | `30`; must be greater than 0 and no more than 300 |
| `OPENAI_API_KEY` | Yes only when `AI_PROVIDER=openai` | Optional provider credential; never selected automatically |
| `OPENAI_MODEL` | No | `gpt-4.1-mini`; used only with explicit OpenAI opt-in |
| `OPENAI_TIMEOUT_SECONDS` | No | `30`; used only with explicit OpenAI opt-in |
| `AI_SERVICE_SHARED_SECRET` | Yes | At least 32 characters; used only for service-to-service authentication |
| `LOG_LEVEL` | No | `INFO`; allowed values: `DEBUG`, `INFO`, `WARNING`, `ERROR`, `CRITICAL` |

The standalone settings default `AI_PROVIDER` to `gemini`; the repository Compose configuration explicitly overrides it with `mock`.

The service can start without the selected provider key or service secret in configuration-validation mode: `/health/live` remains available, `/health/ready` returns `503`, and no LLM call is made. Readiness reports only a status and never returns configuration details. A placeholder or short shared secret is not considered configured. The default `AI_PROVIDER=gemini` does not fall back to OpenAI if Gemini is unavailable or unconfigured.

Set `GEMINI_API_KEY` only in the local `.env` or a managed secret store. For OpenAI, install the optional extra (`python -m pip install -e ".[openai]"`) and explicitly set `AI_PROVIDER=openai`; that provider may incur charges and is not the default. Generate a service secret with a cryptographically secure random generator; for example, in PowerShell:

```powershell
[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
```

Provision the resulting `AI_SERVICE_SHARED_SECRET` to the Spring Boot and AI service deployments through their respective secret stores. Rotate it by coordinating an update on both services; this initial single-secret design does not support overlapping credentials. Never use a provider API key as the service credential.

### Gemini free-tier and data-use constraints

The default model is `gemini-3.5-flash-lite`; both it and `gemini-3.1-flash-lite` are listed as free of charge on the Gemini Developer API [pricing page](https://ai.google.dev/gemini-api/docs/pricing). `GEMINI_MODEL` accepts only these currently verified free-tier model IDs; changing the allowlist requires rechecking Google's current pricing/model availability first. No automatic model or provider fallback, paid-tier setting, billing setup, or retry loop is included. The SDK is configured for one attempt, so rate-limit responses are returned as `429` without automatic retries.

Gemini free-tier quotas are expressed in requests per minute (RPM), tokens per minute (TPM), and requests per day (RPD), and are project/model/account dependent. Google does not guarantee a single fixed quota for every project; check the current project limits in [Google AI Studio](https://ai.google.dev/gemini-api/docs/rate-limits) before use. Quota exhaustion returns a provider rate-limit error; this service does not upgrade the project or switch to a paid model. To avoid charges, use a project with no linked billing account and do not enable paid tier access. If the project does not show free-tier access for the selected model, stop rather than attaching billing.

Google's [pricing page](https://ai.google.dev/gemini-api/docs/pricing) marks free-tier inputs and outputs as used to improve products. The [Gemini API Terms](https://ai.google.dev/gemini-api/terms) state that human reviewers may read, annotate, and process API input/output and warn against submitting sensitive, confidential, or personal information to unpaid services. Send only synthetic, non-sensitive test data; do not send real employee, customer, company-confidential, personal, or regulated data. Recheck the terms and quota documentation before deployment, as availability and terms can change.

## Run locally

From the `ai-service` directory, after setting `GEMINI_API_KEY` and `AI_SERVICE_SHARED_SECRET` in `.env`:

```powershell
uvicorn app.main:app --reload --host 127.0.0.1 --port 8001
```

The process validates setting types at startup. Health checks do not call a provider. Requests made under the Gemini free tier are subject to Google's project quotas and terms; explicit OpenAI selection or a Gemini project with billing enabled can incur charges.

### Health endpoints

- `GET http://127.0.0.1:8001/health/live` returns `200 {"status":"ok"}` while the process is running.
- `GET http://127.0.0.1:8001/health/ready` returns `200` only when required settings and a provider are available; otherwise it returns `503 {"status":"not_ready"}`. It never makes an LLM request.

### Internal text operation

`POST /internal/v1/text/generate` accepts only service-authenticated requests. Example request (use a configured secret without placing it in shell history or logs):

```http
Authorization: Bearer <AI_SERVICE_SHARED_SECRET>
Content-Type: application/json
X-Correlation-ID: 7d1db1aa-0bb5-49e6-b7e0-f53a1aab2c12
```

```json
{
  "prompt": "A short request for text generation",
  "system_prompt": "Optional instructions"
}
```

Response:

```json
{
  "text": "Generated text",
  "model": "gemini-3.5-flash-lite"
}
```

`prompt` is limited to 20,000 characters and `system_prompt` to 4,000 characters. An ASGI-level guard limits the complete raw request body to `MAX_REQUEST_BODY_BYTES` (256 KiB by default) before JSON parsing; it checks `Content-Length` early and counts streamed bytes when that header is missing or inaccurate. The provider output cap is 2,048 tokens. This endpoint remains an internal generic text operation. Prompts and model responses are not logged by the service.

### Internal workflow-definition candidate operation

`POST /internal/v1/workflows/generate` requires the same bearer authentication and correlation header as the internal text operation. Its request has only a bounded `prompt` and an optional `approvalRoleCode` that Spring Boot has already authorized for the target tenant:

```json
{
  "prompt": "Route a purchase request for review when its amount is high.",
  "approvalRoleCode": "PURCHASE_REVIEWER"
}
```

The response is the definition object itself with exactly `triggerType`, `inputSchema`, `definitionMetadata`, `steps`, and `transitions`. The operation requests Gemini JSON structured output and rejects oversized, malformed, duplicate-key, unknown-field, or unsupported candidates with a sanitized `502 PROVIDER_INVALID_RESPONSE`. Request `prompt` is limited to 20,000 characters, the optional role code to 100 characters, and the generated JSON response to 256 KiB (the generation uses an 8,192-token output cap). No role code means the model cannot produce `ROLE` approvals. The only task operation is setting one scalar context value.

FastAPI treats the prompt as untrusted workflow requirements and does not receive session cookies, tenant IDs, database access, or workflow IDs. It returns an unpersisted candidate only: Spring Boot must still perform strict canonical DTO binding, tenant authorization, role verification, graph/input validation, and atomic new-draft persistence. When Gemini is selected, generated prompt content is sent to the configured Gemini Developer API; send only content users intend to share, and never submit confidential or personal data under the free tier. The workflow-generation, assistant, failure-explanation, and optimization routes are available only with a configured Gemini provider or the development `mock` provider. Selecting OpenAI leaves all four FastAPI workflow services unavailable (`503 SERVICE_NOT_READY`), though generic text generation can still use OpenAI. No workflow provider or model fallback is provided.

## Spring Boot integration (implemented)

The backend's `WorkflowAiServiceClient` calls the private authenticated FastAPI routes below. Public backend API routes require a session, active membership in the path tenant, the listed permission, and CSRF for `POST` requests; Spring also applies per-user/per-tenant AI request and concurrency quotas before calling FastAPI.

| Spring Boot route | Spring permission | Internal FastAPI route | Operation |
|---|---|---|---|
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/ai-drafts` | `WORKFLOW_UPDATE` | `POST /internal/v1/workflows/generate` | Returns a workflow-definition candidate; Spring validates it and persists a new draft version. |
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/ai-assistant/messages` | `WORKFLOW_READ` | `POST /internal/v1/workflows/assistant` | Answers a question using the backend-selected workflow context. |
| `POST /api/v1/tenants/{tenantId}/workflow-instances/{instanceId}/ai-failure-explanation` | `WORKFLOW_RUN_READ` | `POST /internal/v1/workflows/failure-explanation` | Explains a failed execution using backend-selected failure evidence. |
| `POST /api/v1/tenants/{tenantId}/workflows/{workflowId}/ai-optimization` | `WORKFLOW_RUN_READ` | `POST /internal/v1/workflows/optimization` | Analyzes the workflow using backend-selected analytics context. |

The separate `POST /internal/v1/text/generate` operation is available to an authenticated internal caller, but the current Spring `WorkflowAiServiceClient` uses the workflow-specific routes in the table rather than this generic operation. Spring sends `Authorization: Bearer <AI_SERVICE_SHARED_SECRET>` and a normalized `X-Correlation-ID`; it does not forward browser cookies, session credentials, tenant IDs, or provider API keys. FastAPI authenticates only the shared service credential and has no end-user or tenant authorization context.

For generation, the optional role code is resolved and authorized by Spring for the target tenant before it is sent. For the other operations, Spring constructs and filters the relevant workflow/analytics/failure context before the call. The candidate from workflow generation remains unpersisted until Spring performs its own strict binding and validation and saves a new draft; generation does not publish or execute a workflow. See [API-DOCUMENTATION.md](../docs/api/API-DOCUMENTATION.md) for user-facing routes and permissions.

The Gemini SDK is configured for one attempt (no automatic retry), and the service also enforces `GEMINI_TIMEOUT_SECONDS` around the asynchronous provider call. With the default timeout of 30 seconds, configure the Spring Boot HTTP-client timeout to at least 35–40 seconds to leave room for service and network overhead. For another provider timeout value, set the caller deadline to that value plus an explicit service/network margin, and ensure the end-to-end request deadline is longer. Explicitly selecting OpenAI uses its separate configured timeout and also disables retries.

| FastAPI status | Stable code | Spring Boot handling suggestion |
|---:|---|---|
| `400` | `VALIDATION_ERROR` | Reject/map invalid AI request; do not retry unchanged input. |
| `401` | `UNAUTHORIZED` | Caller credential is missing or invalid while the server secret is configured; do not retry blindly. |
| `413` | `REQUEST_TOO_LARGE` | The raw request exceeds the configured byte cap; reduce the request. |
| `429` | `PROVIDER_RATE_LIMITED` | Apply bounded backoff at the orchestrating caller if appropriate. |
| `502` | `PROVIDER_FAILURE`, `PROVIDER_INVALID_RESPONSE` | Provider authentication, upstream, or invalid-response failure; details are sanitized. Retry only under an explicit bounded policy. |
| `503` | `SERVICE_NOT_READY` | Server-side service-secret configuration is missing/invalid or required service configuration is unavailable; provider request failures map to `502`. Distinct from caller `401`. Do not retry rapidly. |
| `504` | `PROVIDER_TIMEOUT` | Apply caller deadline and explicit retry policy. |
| `500` | `INTERNAL_ERROR` | Generic service failure; use correlation ID for diagnosis. |

### Authentication and deployment limitations

The shared bearer secret is an initial development service-authentication mechanism, not a complete production identity solution. It has no service identity claims, audience restriction, per-caller authorization, overlap-based rotation, or built-in replay prevention. Production deployments should use TLS, private network controls, a secret manager, rotation procedures, rate/cost limits, and preferably workload identity or mutually authenticated service credentials. The API has no tenant context of its own; Spring Boot must authorize every request before calling it. See [SECURITY.md](SECURITY.md) for the service security controls and limitations.

## Tests

Run all tests from the `ai-service` directory:

```powershell
pytest
```

Tests inject fake providers and mocked Gemini/OpenAI SDK clients; they require neither provider key nor any live or paid provider call.

## Known limitations

- Spring Boot integration is implemented for workflow drafts, assistant responses, failure explanations, and optimization; provider generation still returns candidates/analysis for Spring to validate and use. FastAPI never persists, publishes, or executes workflows.
- Service authentication uses one shared secret and is not sufficient alone for production deployment.
- FastAPI does not receive user or tenant identities and therefore does not implement per-user/per-tenant quotas; the current Spring integration enforces request and concurrency quotas before forwarding. Provider-wide budgets and infrastructure-level controls remain deployment responsibilities.
- Gemini free-tier quotas and data-use terms are controlled by Google and can change; confirm the selected project is genuinely on the unpaid tier and has no billing account linked before using it.
- OpenAI remains packaged only as an optional explicit provider; it is never selected by default and is never a fallback for Gemini.
- Automatic provider retries are disabled; any retry policy must be deliberately bounded and implemented by the authorized caller.