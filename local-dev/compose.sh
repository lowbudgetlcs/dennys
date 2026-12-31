#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "$0")/.."
exec docker compose --project-directory . -f local-dev/compose.yaml -p dennys "$@"
