#!/usr/bin/env bash
# TDD check (#183): reads changed file paths on stdin, fails if production code changed but no test did.
# Production code: backend Java sources, frontend TypeScript and Angular component templates (not specs).
set -euo pipefail

changed=$(cat)
production=$(printf '%s\n' "$changed" \
  | grep -E '^backend/src/main/java/|^frontend/src/app/.*\.(ts|html)$' \
  | grep -vE '\.spec\.ts$' || true)
tests=$(printf '%s\n' "$changed" | grep -E '^backend/src/test/|^frontend/src/.*\.spec\.ts$' || true)

if [ -n "$production" ] && [ -z "$tests" ]; then
  echo "Production code changed:"
  printf '%s\n' "$production" | sed 's/^/  /'
  echo "::error::No test changed. Write the failing test first (CONTRIBUTING.md, 'Code conventions'), or add the 'no-tests-needed' label and explain why in the PR."
  exit 1
fi
echo "OK: no production change without a test change."
