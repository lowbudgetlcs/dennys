#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "$0")/.."
./gradlew installDist
docker build -f docker/Dockerfile -t dennys:dev .
