import argparse
import datetime as dt
import os
import stat
import subprocess
import sys
from pathlib import Path

from deployment_helpers import compose_command, verify_archive


def main() -> int:
    root = Path(__file__).resolve().parents[1]
    parser = argparse.ArgumentParser(description="Create a local custom-format PostgreSQL backup.")
    parser.add_argument(
        "--output",
        type=Path,
        default=root / ".local-backups" / f"flowforge-{dt.datetime.now(dt.timezone.utc):%Y%m%dT%H%M%SZ}.dump",
        help="Output path; the file must not already exist.",
    )
    arguments = parser.parse_args()
    output = arguments.output.resolve()
    output.parent.mkdir(parents=True, exist_ok=True)
    partial = output.with_name(output.name + ".partial")
    if output.exists() or partial.exists():
        parser.error("The output or partial file already exists; choose a new output path.")

    try:
        with partial.open("xb") as stream:
            if os.name != "nt":
                os.chmod(partial, stat.S_IRUSR | stat.S_IWUSR)
            result = subprocess.run(
                compose_command(
                    "exec",
                    "--no-TTY",
                    "postgres",
                    "sh",
                    "-c",
                    'pg_dump --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" '
                    "--format=custom --no-owner --no-acl --no-password",
                ),
                stdout=stream,
                check=False,
            )
        if result.returncode != 0:
            raise RuntimeError(f"pg_dump exited with status {result.returncode}.")
        verify_archive(partial)
        partial.rename(output)
    except Exception as exc:
        partial.unlink(missing_ok=True)
        print(f"Backup failed: {exc}", file=sys.stderr)
        return 1

    print(f"Created and archive-validated backup: {output}")
    print("A successful restore test is still required before treating this backup as recoverable.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())