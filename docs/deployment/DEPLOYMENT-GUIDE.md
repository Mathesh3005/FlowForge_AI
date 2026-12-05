# Deployment Guide

Deployment is not yet verified. Before exposing the backend, supply database credentials from a secret manager, enable HTTPS, set `SESSION_COOKIE_SECURE=true`, and configure allowed ingress/network access. Keep `ddl-auto=validate`; use reviewed, forward-only Flyway migrations. Expose only required Actuator endpoints and configure production logging, metrics, backups, migration rollback/recovery procedures, and alerting. Perform security and integration verification against the deployment database before release.
