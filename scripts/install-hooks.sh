#!/usr/bin/env bash
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"
hooks=$(git rev-parse --git-path hooks)
mkdir -p "$hooks"
install -m 755 scripts/pre-commit "$hooks/pre-commit"
