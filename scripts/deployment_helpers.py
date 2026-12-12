import os
import subprocess
from pathlib import Path


PROJECT_ROOT = Path(__file__).resolve().parents[1]


def compose_command(*arguments: str) -> list[str]:
    command = ["docker", "compose"]
    project_name = os.environ.get("FLOWFORGE_COMPOSE_PROJECT")
    if project_name:
        command.extend(["--project-name", project_name])
    command.extend([
        "--project-directory",
        str(PROJECT_ROOT),
        "--file",
        str(PROJECT_ROOT / "compose.yaml"),
        *arguments,
    ])
    return command


def verify_archive(archive: Path) -> None:
    with archive.open("rb") as stream:
        result = subprocess.run(
            compose_command("exec", "--no-TTY", "postgres", "pg_restore", "--list", "--no-password"),
            stdin=stream,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            check=False,
        )
    if result.returncode != 0:
        message = result.stderr.decode("utf-8", errors="replace").strip()
        raise RuntimeError(f"pg_restore could not read the backup archive: {message}")


def run_in_postgres(*arguments: str, input_stream=None, capture_output: bool = False) -> subprocess.CompletedProcess:
    return subprocess.run(
        compose_command("exec", "--no-TTY", "postgres", *arguments),
        stdin=input_stream,
        stdout=subprocess.PIPE if capture_output else None,
        stderr=subprocess.PIPE if capture_output else None,
        check=False,
    )