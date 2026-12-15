import argparse
import re
import sys
from pathlib import Path

from deployment_helpers import run_in_postgres, verify_archive


RECOVERY_DATABASE_PATTERN = re.compile(r"^flowforge_recovery_[a-z0-9_]{1,48}$")


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Restore a custom-format backup to a new, isolated recovery database."
    )
    parser.add_argument("archive", type=Path)
    parser.add_argument("--database", required=True, help="New database name beginning flowforge_recovery_.")
    arguments = parser.parse_args()
    if not arguments.archive.is_file():
        parser.error("The backup archive does not exist or is not a file.")
    if not RECOVERY_DATABASE_PATTERN.fullmatch(arguments.database):
        parser.error("The recovery database must match flowforge_recovery_<lowercase-name>.")

    archive = arguments.archive.resolve()
    try:
        verify_archive(archive)
        query = f"SELECT 1 FROM pg_database WHERE datname = '{arguments.database}'"
        exists = run_in_postgres(
            "sh",
            "-c",
            'psql --username "$POSTGRES_USER" --dbname postgres --no-password '
            '--tuples-only --no-align --command "$1"',
            "sh",
            query,
            capture_output=True,
        )
        if exists.returncode != 0:
            raise RuntimeError(exists.stderr.decode("utf-8", errors="replace").strip())
        if exists.stdout.decode("utf-8", errors="replace").strip():
            raise RuntimeError("The recovery database already exists; no existing database was changed.")

        created = run_in_postgres(
            "sh",
            "-c",
            'createdb --username "$POSTGRES_USER" --owner=flowforge_db_owner --no-password "$1"',
            "sh",
            arguments.database,
            capture_output=True,
        )
        if created.returncode != 0:
            raise RuntimeError(created.stderr.decode("utf-8", errors="replace").strip())

        schema_owner = run_in_postgres(
            "sh",
            "-c",
            'psql --username "$POSTGRES_USER" --dbname "$1" --no-password --set ON_ERROR_STOP=1 '
            '--command "ALTER SCHEMA public OWNER TO flowforge_migrator"',
            "sh",
            arguments.database,
            capture_output=True,
        )
        if schema_owner.returncode != 0:
            raise RuntimeError(schema_owner.stderr.decode("utf-8", errors="replace").strip())

        with archive.open("rb") as stream:
            restored = run_in_postgres(
                "sh",
                "-c",
                'pg_restore --username "$POSTGRES_USER" --role=flowforge_migrator '
                '--dbname "$1" --exit-on-error '
                "--no-owner --no-acl --no-password",
                "sh",
                arguments.database,
                input_stream=stream,
                capture_output=True,
            )
        if restored.returncode != 0:
            raise RuntimeError(restored.stderr.decode("utf-8", errors="replace").strip())

        privileges = run_in_postgres(
            "sh",
            "-c",
            'psql --username "$POSTGRES_USER" --dbname "$1" --no-password --set ON_ERROR_STOP=1 '
            '--command "GRANT USAGE ON SCHEMA public TO flowforge_app; '
            'GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO flowforge_app; '
            'GRANT USAGE, SELECT, UPDATE ON ALL SEQUENCES IN SCHEMA public TO flowforge_app; '
            'ALTER DEFAULT PRIVILEGES FOR ROLE flowforge_migrator IN SCHEMA public '
            'GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO flowforge_app; '
            'ALTER DEFAULT PRIVILEGES FOR ROLE flowforge_migrator IN SCHEMA public '
            'GRANT USAGE, SELECT, UPDATE ON SEQUENCES TO flowforge_app; '
            'REVOKE ALL PRIVILEGES ON TABLE public.flyway_schema_history FROM flowforge_app; '
            'REVOKE ALL PRIVILEGES ON TABLE public.audit_logs FROM flowforge_app; '
            'GRANT SELECT, INSERT ON TABLE public.audit_logs TO flowforge_app"',
            "sh",
            arguments.database,
            capture_output=True,
        )
        if privileges.returncode != 0:
            raise RuntimeError(privileges.stderr.decode("utf-8", errors="replace").strip())

        status = run_in_postgres(
            "sh",
            "-c",
            'psql --username "$POSTGRES_USER" --dbname "$1" --no-password '
            '--tuples-only --no-align --command '
            '"SELECT count(*) FROM public.flyway_schema_history WHERE version = \'16\' AND success"',
            "sh",
            arguments.database,
            capture_output=True,
        )
        if status.returncode != 0 or status.stdout.decode("utf-8", errors="replace").strip() != "1":
            raise RuntimeError("Recovery database did not contain a successful V16 Flyway record.")
    except Exception as exc:
        print(f"Restore verification failed: {exc}", file=sys.stderr)
        print("Any newly created recovery database was left in place for inspection; it was not dropped.", file=sys.stderr)
        return 1

    print(f"Restore and V16 migration-history verification succeeded in {arguments.database}.")
    print("This verified only the local test database and archive; production recovery still requires a drill.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())