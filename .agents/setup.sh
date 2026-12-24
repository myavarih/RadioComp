#!/usr/bin/env bash
set -euo pipefail

if [ -d cloudflare-worker ] && command -v npm >/dev/null 2>&1; then
  (cd cloudflare-worker && npm ci --no-audit --no-fund)
fi

if [ -f gradlew ]; then
  chmod +x gradlew
  ./gradlew --version >/dev/null 2>&1 || true
fi
