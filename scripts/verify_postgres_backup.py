import argparse
import sys
from pathlib import Path

from deployment_helpers import verify_archive


def main() -> int:
    parser = argparse.ArgumentParser(description="Check that pg_restore can read a PostgreSQL archive.")
    parser.add_argument("archive", type=Path)
    arguments = parser.parse_args()
    if not arguments.archive.is_file():
        parser.error("The backup archive does not exist or is not a file.")
    try:
        verify_archive(arguments.archive.resolve())
    except Exception as exc:
        print(f"Archive validation failed: {exc}", file=sys.stderr)
        return 1
    print("Custom-format archive listing succeeded; database restoration has not been verified.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())