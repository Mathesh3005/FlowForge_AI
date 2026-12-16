# Database migrations and releases

## Guarantees and restrictions

The existing Flyway migrations V1–V16 are preserved. No applied migration is edited or deleted by this deployment work. Hibernate remains `ddl-auto=validate`; production Flyway validation is enabled. The regular backend is configured with Flyway disabled in the production profile and explicitly disabled for the local backend container. This prevents a fleet of backend replicas from racing to perform schema changes on startup.

The local Compose `migrate` service is a one-shot backend image process that waits for PostgreSQL health, uses the separate `flowforge_migrator` login, activates Flyway, and exits before the backend is started. It enables Spring lazy initialization so the non-web migration process does not eagerly construct unrelated web/security beans. In production, run the same immutable backend image as one controlled job with the `prod` profile, `SPRING_MAIN_WEB_APPLICATION_TYPE=none`, `SPRING_MAIN_LAZY_INITIALIZATION=true`, and migration credentials. The migration role must be non-superuser and must have permission to change the application schema only.

## Required release order

1. **Verify connectivity:** check PostgreSQL version, DNS/network reachability, certificate chain and hostname, `sslmode=verify-full`, database name, and role privileges. Confirm production DB backups/recovery path before changing schema.
2. **Run one migration job:** set `SPRING_PROFILES_ACTIVE=prod`, `SPRING_FLYWAY_ENABLED=true`, `SPRING_MAIN_WEB_APPLICATION_TYPE=none`, `SPRING_MAIN_LAZY_INITIALIZATION=true`, `DB_USERNAME=flowforge_migrator`, and migration-only `DB_PASSWORD`. Provide the required production AI URL/shared secret, HTTPS/session/proxy settings, HTTPS verification URL, and SMTP TLS mode because prod startup validators require them even when the migration job does not call AI or send mail. SMTP credentials are required only when registration is enabled. Never pass secrets as committed files or image build args.
3. **Verify status:** inspect Flyway logs and `flyway_schema_history` using a controlled read-only query. Require successful validation and no pending migrations before continuing. A failure is a release stop.
4. **Roll out backend:** use the same release image with `SPRING_PROFILES_ACTIVE=prod`, `SPRING_FLYWAY_ENABLED=false`, and only the restricted runtime `flowforge_app` credentials. Wait for readiness and smoke-test before shifting traffic.
5. **Start/verify AI:** keep FastAPI private, verify `/health/live` and `/health/ready` internally, and verify Spring's `aiService` readiness indicator. Use approved provider credentials only when AI use is explicitly enabled.
6. **Publish frontend:** serve immutable Vite assets behind the same HTTPS origin and route `/api/` to the healthy backend.
7. **Smoke test and observe:** verify auth/CSRF, API routing, logs/alerts, DB persistence, AI timeout/error behavior, and recovery procedures before declaring release complete.

## Local migration commands

After creating and filling a local `.env` from `.env.example`:

```powershell
docker compose config --quiet
docker compose up --detach postgres ai-service
docker compose run --rm migrate
docker compose up --build --detach backend frontend
docker compose ps
```

The normal `docker compose up --build --detach` sequence also waits for the migration service because the backend declares `service_completed_successfully`. To explicitly check the migration history in the local database:

```powershell
docker compose exec postgres psql -U flowforge_admin -d flowforge_ai -c "SELECT version, success FROM public.flyway_schema_history ORDER BY installed_rank;"
```

Use the configured local admin username/database if changed. This command is a local check, not a production credential pattern. Avoid `docker compose config` without `--quiet` when secrets have been loaded, because the rendered output can contain substituted secret values.

## PostgreSQL role boundaries

`flowforge_db_owner` is a non-login role that owns the database. `flowforge_migrator` is the separate login used by the migration job; it owns the `public` schema and the application objects created by Flyway, can connect, and can create or alter objects in that schema, but does not have database-level `CREATE`. The role setup grants `flowforge_app` schema `USAGE` and configures default privileges for objects created by `flowforge_migrator` in `public`: `SELECT`, `INSERT`, `UPDATE`, and `DELETE` on ordinary tables, and `USAGE`, `SELECT`, and `UPDATE` on sequences. `flowforge_app` is the restricted runtime login, not an owner or migration role.

The `db/migration/afterMigrate.sql` callback revokes all `flowforge_app` privileges on `flyway_schema_history` and `audit_logs`, then grants only `SELECT` and `INSERT` on `audit_logs`. It skips those statements when `flowforge_app` is absent, as in isolated integration-test databases. These table-specific restrictions override the ordinary default DML grants. Migration V15 also installs database triggers rejecting `UPDATE`, `DELETE`, and `TRUNCATE` on `audit_logs`; the runtime grants and trigger provide separate protections.

Run these read-only checks against the target database after provisioning or a migration job:

```sql
SELECT datname, pg_get_userbyid(datdba) AS owner,
       has_database_privilege('flowforge_migrator', oid, 'CONNECT') AS migrator_connect,
       has_database_privilege('flowforge_migrator', oid, 'CREATE') AS migrator_database_create
FROM pg_database WHERE datname = current_database();

SELECT nspname, pg_get_userbyid(nspowner) AS owner,
       has_schema_privilege('flowforge_migrator', oid, 'CREATE') AS migrator_schema_create
FROM pg_namespace WHERE nspname = 'public';

SELECT c.relname,
       has_table_privilege('flowforge_app', c.oid, 'SELECT') AS app_select,
       has_table_privilege('flowforge_app', c.oid, 'INSERT') AS app_insert,
       has_table_privilege('flowforge_app', c.oid, 'UPDATE') AS app_update,
       has_table_privilege('flowforge_app', c.oid, 'DELETE') AS app_delete
FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public' AND c.relname IN ('flyway_schema_history', 'audit_logs')
ORDER BY c.relname;
```

Expected: database owner `flowforge_db_owner`; `public` schema and Flyway-created application objects owned by `flowforge_migrator`; migrator `CONNECT=true`, database `CREATE=false`, and schema `CREATE=true`; the app has no privileges on Flyway history and only `SELECT`/`INSERT` on audit logs. The audit table's database trigger rejects mutation even if a future grant is accidentally broadened.

This is a security boundary, not a reversible convenience setting. Never grant the runtime role access to `flyway_schema_history`, `UPDATE`/`DELETE`/`TRUNCATE` on `audit_logs`, ownership, DDL, or trigger-management privileges; do not remove the callback or audit triggers to make a rollback easier. Database recovery is a restore to an isolated target followed by an explicit release/data decision, not a privilege rollback. If a grant or owner is found to have drifted, stop and use a reviewed forward-only repair that preserves these restrictions.

## Verification and migration failure

Before a production release, test the exact image and migration set against a disposable, production-version PostgreSQL database with a representative schema/data snapshot that has been appropriately sanitized. Verify repeat startup, Flyway validation, expected schema changes, runtime role access, application compatibility, and backup restoration. The existing migration integration tests are useful but do not constitute production-data or rollback verification.

If Flyway validation or migration fails:

- Stop the release and do not start/scale the backend against a partially changed schema.
- Preserve database and logs; capture migration version, SQL state, and sanitized error details without passwords or customer data.
- Determine whether the migration transaction rolled back and inspect schema/history using reviewed read-only queries.
- Never delete schema history, reset Flyway, drop/recreate the database, or manually mark a migration successful to force startup.
- Prepare a reviewed forward-fix migration where safe. If restoration is required, use the approved backup/PITR plan and its tested recovery procedure, accounting for writes lost since the restore point.
- Resume only after schema state, migration history, application compatibility, and recovery options have been independently confirmed.

## Forward fixes and rollback

Do not edit an already-applied `V1`–`V16` file. Correct mistakes with a new, reviewed forward migration. Application rollback is safe only when the prior binary remains compatible with the new schema; determine this for each release. Database rollback is not assumed or implemented. Do not describe destructive down-migrations as supported. Database recovery means restoring a tested backup/PITR to an isolated target and making an explicit data-loss/traffic decision; it is not an automatic reversal of Flyway.

The migration image invocation is provider-specific at runtime. Inject JDBC URL, CA material, role/password, and required prod validator settings through the platform's secret and config facilities; use immutable image digests and serialize migration jobs so only one can run at a time.