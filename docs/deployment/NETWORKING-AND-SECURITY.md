# Networking and security

## Intended production topology

```text
Internet
   |
   v
HTTPS reverse proxy / load balancer (certificate, ingress policy)
   |
   +-- same-origin static React frontend
   |         |
   |         +-- /api/ --> Spring Boot (private)
   |
   +-- no public route --> PostgreSQL (private, verified TLS)
   |
   +-- no public route --> FastAPI (private, Spring-only, HTTPS boundary)
```

The React client is configured for same-origin API paths. The local Nginx configuration provides SPA fallback, routes `/api/` to `backend:8080`, limits request bodies to 1 MiB, uses bounded upstream timeouts, disables server version disclosure, emits security headers, and avoids query strings in its access-log format. Its CSP permits only same-origin scripts and connections. Validate CSP against the production frontend before rollout; do not broaden it with wildcard origins.

## Local Compose boundary

The current Compose file defines three networks and uses these memberships:

| Service | Networks |
|---|---|
| `frontend` | `frontend-api` |
| `backend` | `frontend-api`, `database`, `backend-ai` |
| `postgres` | `database` |
| `migrate` | `database` |
| `ai-service` | `backend-ai` |

`database` and `backend-ai` are `internal: true`; `frontend-api` is a regular bridge network. The frontend and PostgreSQL do not share a network, the frontend and AI service do not share a network, and PostgreSQL and AI do not share a network. The backend shares only the intended service paths: frontend/API, database, and backend/AI. The migrator is attached only to `database` for its next execution.

Because `frontend-api` is not internal and the backend is attached to it, the backend has outbound network connectivity through that bridge; it is not internal-network-only. This egress is separate from host port publication. The frontend is the only service with a host port, bound to `127.0.0.1:${FRONTEND_PORT:-8088}`. Backend, PostgreSQL, and AI ports are not published to the host. The local stack uses HTTP on the host-loopback frontend endpoint and does not provide public TLS. Do not bind it to `0.0.0.0` or expose it via port forwarding.

The AI service is attached only to the internal `backend-ai` network, so it has no external-provider egress in this Compose topology. The configured Compose default is the local mock provider; Gemini/OpenAI calls cannot reach their remote APIs unless a separately reviewed egress design changes that isolation.

Nginx overwrites `X-Forwarded-For` with the peer address it sees and sets its own host/proto values. This is safe for the direct local path but is not sufficient configuration for a separate public TLS-terminating proxy placed in front of it. Production proxying must establish a clear trust boundary and preserve the original HTTPS scheme only from a configured, trusted edge.

## TLS and forwarded-header trust

Choose one Spring TLS mode before production startup:

- **Direct TLS:** Spring terminates TLS itself; set `HTTPS_TERMINATION=direct`, enable the Spring SSL listener, and mount certificates privately with rotation/renewal procedures. Do not expose the unencrypted listener.
- **Proxy TLS:** an explicitly trusted edge terminates TLS; set `HTTPS_TERMINATION=proxy`, `SERVER_FORWARD_HEADERS_STRATEGY=native`, and `SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES` to a bounded regex containing only the actual proxy source addresses. The edge must strip all client-supplied `Forwarded`/`X-Forwarded-*` values and set authoritative replacements. Prevent clients from reaching the backend except through that edge.

Never trust `0.0.0.0/0`, arbitrary user-supplied headers, a broad regex, or an unverified proxy chain. Re-run the existing `ProductionSessionSecurityValidator` tests when changing proxy settings. The current local Nginx listens on HTTP and is not itself a TLS termination design.

## Same-origin API, CORS, and browser security

Keep frontend and API on one HTTPS origin; route `/api/` to Spring. No wildcard credentialed CORS policy is added. Do not introduce cross-origin cookies as a shortcut. Keep session cookies `Secure`, `HttpOnly`, and `SameSite=Lax` or stricter in production; retain CSRF protection and same-origin behavior. Local HTTP intentionally overrides secure cookies only in the local profile.

Frontend Nginx adds `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy`, and a restrictive CSP; content under `/assets/` is long-cacheable while the SPA entry point revalidates. Production must add TLS HSTS at the actual HTTPS edge after confirming the entire hostname/subdomain policy. Do not claim HSTS from the current local HTTP server.

## Request and timeout bounds

The local edge caps request bodies at 1 MiB; Spring also has an application request-body bound and AI calls have explicit connect/read timeouts and response-size limits. Preserve or lower these limits according to product API needs. Configure the external edge with compatible body limits, connection/header/read timeouts, rate limits, and slow-client protection. Avoid retrying non-idempotent workflow operations at the proxy.

## Private service authentication

Only Spring should call FastAPI. The backend attaches a bearer secret and correlation ID; FastAPI protects internal API operations with the shared secret and returns sanitized errors. Health routes reveal status only and must remain private. Production Spring configuration rejects non-HTTPS AI service URLs; provide internal HTTPS or an authenticated TLS service proxy before activating AI processing. Rotate the shared secret with a planned overlap mechanism or coordinated rollout; the current shared-secret design does not provide workload identity or zero-downtime rotation by itself.

PostgreSQL accepts only private application/migration sources, uses distinct roles, and in production must use verified TLS (`sslmode=verify-full`). Do not publish database or AI ports through a firewall, service load balancer, tunnel, or public DNS.

## Image and runtime controls

The three Dockerfiles use multi-stage builds where useful and non-root runtime users. Compose additionally uses read-only root filesystems for backend/AI/frontend, temporary writable filesystems for runtime temp directories, dropped Linux capabilities, `no-new-privileges`, CPU/memory/PID caps, health checks, and restart policies. The local database container keeps its data volume writable. Harden production with digest-pinned images, image scanning/SBOM/signing, patch updates, secret mounts, runtime network policies, host patching, and encrypted storage; those provider controls are not supplied by this repository.

## Local TLS later

No real domain, CA, certificate, or public proxy is included. When one is selected, provision certificates through the chosen platform's approved ACME/PKI flow, terminate TLS at the selected edge, disable direct public access to application ports, set the exact public verification URL, configure the verified proxy addresses, test forwarded-header spoofing and redirects, then enforce HSTS. Do not place certificate private keys in Git, image layers, Compose YAML, or Vite build variables.