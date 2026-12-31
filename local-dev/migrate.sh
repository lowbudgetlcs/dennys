#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "$0")"
./compose.sh run --rm flyway migrate
