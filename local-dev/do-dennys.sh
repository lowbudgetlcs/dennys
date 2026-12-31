#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "$0")/.."

exec ./gradlew --console=plain run -PconfigFile=local-dev/configs/dennys.config \
  --args="-host=127.0.0.1 -port=${DENNYS_PORT:-9292}" "$@"
