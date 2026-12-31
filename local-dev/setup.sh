#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "$0")"

case "$*" in
  down) exec ./compose.sh --profile '*' down ;;
  reset) ./compose.sh --profile '*' down --volumes ;;
  ''|up) ;;
  *) echo "Usage: $0 [up|down|reset]" >&2; exit 2 ;;
esac

./compose.sh up --wait db
./migrate.sh
