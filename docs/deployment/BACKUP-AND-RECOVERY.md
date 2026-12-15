# PostgreSQL backup and recovery

## What exists and what it proves

The local helper scripts create a PostgreSQL custom-format archive, ask `pg_restore --list` to parse it, and can restore it to a new database whose name begins `flowforge_recovery_`. The restore helper refuses to overwrite an existing recovery database and does not drop a partially restored database on error. It checks for a successful V16 Flyway history record after restoration.

Archive listing verifies archive readability only. A backup is not considered recoverable until an isolated restore and application-level recovery check have succeeded. These scripts use the local Compose Postgres container and its local administrative role; they are not a production backup agent, do not encrypt backups, do not configure off-site storage, and do not prove a production restore.

## Local commands (PowerShell)

Start the local Compose database first. Then, from the repository root:

```powershell
python .\scripts\backup_postgres.py
python .\scripts\verify_postgres_backup.py .\.local-backups\flowforge-YYYYMMDDTHHMMSSZ.dump
python .\scripts\restore_postgres.py .\.local-backups\flowforge-YYYYMMDDTHHMMSSZ.dump --database flowforge_recovery_drill1
```

The backup script chooses a UTC timestamped file under `.local-backups` by default. The folder is Git-ignored. Substitute the actual generated filename. The restore helper creates only a new recovery database, owned by the non-login `flowforge_db_owner`, refuses an existing target, and leaves a newly created database in place after an error for inspection. It assigns the `public` schema and restored objects to `flowforge_migrator`, then applies runtime-role grants/default privileges only within the recovery database. It removes all `flowforge_app` privileges from `flyway_schema_history` and limits `audit_logs` to `SELECT` and `INSERT`. Keep the recovery database until the comparisons below pass. If the stack was started with a non-default Compose project name, set `FLOWFORGE_COMPOSE_PROJECT` to that same name before running the helper scripts.

## Verify recovery ownership and grants

After the helper succeeds, confirm the recovery database owner and schema scope with read-only queries. Replace the example database name with the exact recovery target; do not run these checks against or alter an existing recovery database unless it is the target of an approved restore drill.

```sql
SELECT datname, pg_get_userbyid(datdba) AS owner,
       has_database_privilege('flowforge_migrator', oid, 'CONNECT') AS migrator_connect,
       has_database_privilege('flowforge_migrator', oid, 'CREATE') AS migrator_database_create
FROM pg_database WHERE datname = 'flowforge_recovery_drill1';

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

Expected: recovery database owner `flowforge_db_owner`, migrator `CONNECT=true`, database `CREATE=false`, and `public` schema `CREATE=true`. `flowforge_app` must have no privileges on Flyway history and only `SELECT`/`INSERT` on audit logs; both audit triggers should remain enabled. The Flyway `afterMigrate.sql` callback reapplies the same two table-specific exceptions after later migration runs.

## Compare the source and restored database (PowerShell)

After restoration succeeds, compare the original and recovery databases using read-only queries. These report exact table row counts, relation/index/constraint inventories and properties, routine/trigger definitions, Flyway records, and a fingerprint for the non-sensitive permission reference rows; they do not select application row contents. Run from the repository root:

```powershell
$recoveryDatabase = 'flowforge_recovery_drill1'
$verificationSql = @'
SELECT 'table|' || schemaname || '.' || tablename || '|' ||
  (xpath('//n/text()', query_to_xml(format('SELECT count(*) AS n FROM %I.%I', schemaname, tablename), false, true, '')))[1]::text
FROM pg_tables WHERE schemaname = 'public' ORDER BY tablename;
SELECT 'relation|' || c.relkind::text || '|' || c.relname || '|' || pg_get_userbyid(c.relowner)
FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public' AND c.relkind IN ('r','p','v','m','S','f','i','I') ORDER BY c.relkind,c.relname;
SELECT 'index|' || tbl.relname || '|' || idx.relname || '|' || ix.indisunique::text || '|' || ix.indisprimary::text || '|' || ix.indisvalid::text || '|' || ix.indisready::text || '|' || ix.indkey::text
FROM pg_index ix JOIN pg_class idx ON idx.oid = ix.indexrelid JOIN pg_namespace n ON n.oid = idx.relnamespace JOIN pg_class tbl ON tbl.oid = ix.indrelid
WHERE n.nspname = 'public' ORDER BY tbl.relname,idx.relname;
SELECT 'constraint|' || c.conrelid::regclass::text || '|' || c.conname || '|' || c.contype::text || '|' || c.convalidated::text || '|' || c.condeferrable::text || '|' || c.condeferred::text || '|' || c.confupdtype::text || '|' || c.confdeltype::text || '|' || COALESCE(c.confrelid::regclass::text,'')
FROM pg_constraint c JOIN pg_namespace n ON n.oid = c.connamespace WHERE n.nspname = 'public' ORDER BY c.conrelid::regclass::text,c.conname;
SELECT 'constraint_count|' || contype::text || '|' || count(*)::text || '|all_validated=' || bool_and(convalidated)::text
FROM pg_constraint c JOIN pg_namespace n ON n.oid = c.connamespace WHERE n.nspname = 'public' GROUP BY contype ORDER BY contype;
SELECT 'trigger|' || c.relname || '|' || t.tgname || '|' || t.tgenabled::text || '|' || pg_get_triggerdef(t.oid)
FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public' AND NOT t.tgisinternal ORDER BY c.relname,t.tgname;
SELECT 'routine|' || p.oid::regprocedure::text || '|' || p.prokind::text
FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace WHERE n.nspname = 'public' AND p.prokind IN ('f','p') ORDER BY p.oid::regprocedure::text;
SELECT 'routine_fingerprint|' || md5(COALESCE(string_agg(pg_get_functiondef(p.oid), chr(10) ORDER BY p.oid::regprocedure::text), ''))
FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace WHERE n.nspname = 'public' AND p.prokind IN ('f','p');
SELECT 'flyway|' || installed_rank::text || '|' || COALESCE(version,'NULL') || '|' || success::text || '|' || COALESCE(checksum::text,'NULL')
FROM public.flyway_schema_history ORDER BY installed_rank;
SELECT 'permissions_fingerprint|' || count(*)::text || '|' || md5(COALESCE(string_agg(to_jsonb(p)::text, chr(10) ORDER BY to_jsonb(p)::text), ''))
FROM public.permissions p;
'@

function Get-DatabaseEvidence([string]$database) {
    $output = @(& 'docker.exe' 'compose' 'exec' '--no-TTY' 'postgres' 'psql' '--username' 'flowforge_admin' '--dbname' $database '--no-password' '--tuples-only' '--no-align' '--command' $verificationSql)
    if ($LASTEXITCODE -ne 0) { throw "Read-only verification failed for $database" }
    $output
}

$sourceEvidence = @(Get-DatabaseEvidence 'flowforge_ai')
$recoveryEvidence = @(Get-DatabaseEvidence $recoveryDatabase)
$differences = @(Compare-Object -ReferenceObject $sourceEvidence -DifferenceObject $recoveryEvidence)
if ($differences.Count -gt 0) { $differences; throw 'Source and recovery evidence differs; retain the recovery database for investigation.' }
Write-Output "Matched evidence rows: $($sourceEvidence.Count)"
```

The normalized comparison covers table names and exact counts, object/index/constraint inventories and properties, successful Flyway rows, routine/trigger definitions, and the permission fingerprint. Inspect check and partial-index expression text separately because PostgreSQL may render equivalent expressions with different redundant casts/parentheses after dump and restore:

```powershell
$expressionSql = @'
SELECT 'partial_index|' || idx.relname || '|' || pg_get_indexdef(idx.oid)
FROM pg_index ix JOIN pg_class idx ON idx.oid = ix.indexrelid JOIN pg_namespace n ON n.oid = idx.relnamespace
WHERE n.nspname = 'public' AND ix.indpred IS NOT NULL ORDER BY idx.relname;
SELECT 'check|' || c.conrelid::regclass::text || '|' || c.conname || '|' || pg_get_constraintdef(c.oid)
FROM pg_constraint c JOIN pg_namespace n ON n.oid = c.connamespace
WHERE n.nspname = 'public' AND c.contype = 'c' ORDER BY c.conrelid::regclass::text,c.conname;
'@
foreach ($database in @('flowforge_ai', $recoveryDatabase)) {
    Write-Output "Expression review: $database"
    docker compose exec --no-TTY postgres psql --username flowforge_admin --dbname $database --no-password --tuples-only --no-align --command $expressionSql
    if ($LASTEXITCODE -ne 0) { throw "Expression review failed for $database" }
}
```

Inspect expression-only differences for identical allowed values and index conditions rather than treating raw formatting as data loss. For other populated application tables, add an approved, non-revealing count or fingerprint check; never print row contents, credentials, or personal data.

Only after all checks pass, remove the exact recovery database created for this drill. This guard rejects the original database name; do not use `docker compose down -v`, `dropdb` on any other target, or volume-removal commands:

```powershell
if ($recoveryDatabase -notmatch '^flowforge_recovery_[a-z0-9_]{1,48}$') { throw 'Refusing to remove a non-recovery database.' }
docker compose exec --no-TTY postgres dropdb --username flowforge_admin --no-password $recoveryDatabase
if ($LASTEXITCODE -ne 0) { throw 'Recovery database cleanup failed.' }
```

Verify the named database is absent with a `SELECT datname FROM pg_database WHERE datname = '<exact recovery database name>'` query against the `postgres` database. Confirm the original database and Compose volume remain present; do not remove or recreate the original volume.

## Verified local drill (2026-12-12)

The local source was `flowforge_ai` (owner `flowforge_migrator`) on the named volume `flowforge-ai_postgres-data`. `flowforge_admin` is a login superuser; `flowforge_migrator` and `flowforge_app` are login non-superusers without `CREATEDB` or `CREATEROLE`. The archive `.local-backups/flowforge-20261212T142953Z.dump` was 92,724 bytes, custom-format, Git-ignored, and readable by `pg_restore --list`. It restored into `flowforge_recovery_20261212_drill1`; all 26 public table counts, 126 relation objects, 100 indexes, 303 constraints (all validated), 2 routines, 2 triggers, and 16 successful Flyway records matched. The `permissions` table had 21 rows and its non-revealing fingerprint matched; other application tables were empty. The recovery database was removed only after these checks passed. The source database and named volume were preserved; this was a local database-level drill, not a production or application-cutover test.

For production readiness, also connect the application using the runtime role to a dedicated recovery deployment, exercise representative read-only application behavior, and record measured elapsed time and data loss. The helper's migration-row check alone does not establish application-level recoverability.

## Production backup requirements (not implemented by local scripts)

Choose either a managed PostgreSQL point-in-time recovery/backup capability or an operator-run, tested `pg_dump`/physical backup strategy. The production plan must specify:

- Automated schedule, backup consistency method, encryption at rest/in transit, key ownership/rotation, and immutable or deletion-protected off-site copies in a separate failure domain.
- Retention tiers and deletion controls approved for data classification, contractual/regulatory obligations, and privacy erasure needs; do not adopt a sample duration without review.
- Monitoring for backup job start/success/failure, archive size anomalies, storage capacity, last successful restorable point, replication/PITR lag where relevant, and key expiry.
- Restore runbook to a new isolated database, TLS verification, role/privilege recreation, Flyway validation, application compatibility checks, traffic cutover approval, and secure handling of the previous instance.
- Access limited to backup operators; encrypt local temporary archives and securely handle them. Never place production dumps in the repository or ordinary developer workstations.

Set RPO (maximum acceptable data loss) and RTO (maximum acceptable recovery duration) as explicit service/business targets. They are **not verified guarantees** until measured by recurring restore drills on the actual provider, data size, backup method, and region.

## Incident handling

On a suspected data incident, freeze destructive operations, preserve audit evidence, determine the last trusted recovery point, involve the data/security owner, and select an isolated restore target. Do not overwrite or reset the primary database as a first response. Reconcile writes made after the restore point using an approved data-recovery decision; record any data loss and obtain explicit approval before reopening traffic.

The repo has no production database provider, encryption key store, off-site target, backup schedule, retention policy, restore SLA, or successful production restore record. Those remain release blockers until implemented and exercised.