#!/usr/bin/env bash
# Tests for tests-changed.sh (#183). Run: .github/scripts/tests-changed.test.sh
set -u
here=$(dirname "$0")
failures=0

expect() {
  local expected=$1 description=$2 files=$3 actual
  if printf '%s\n' "$files" | "$here/tests-changed.sh" > /dev/null 2>&1; then actual=pass; else actual=fail; fi
  if [ "$actual" = "$expected" ]; then
    echo "ok   $description"
  else
    echo "FAIL $description: expected $expected, got $actual"
    failures=$((failures + 1))
  fi
}

expect fail "Java change without test" "backend/src/main/java/at/leoway/api/X.java"
expect pass "Java change with backend test" "backend/src/main/java/at/leoway/api/X.java
backend/src/test/java/at/leoway/api/XTest.java"
expect fail "TypeScript change without spec" "frontend/src/app/home/home-page.ts"
expect pass "TypeScript change with spec" "frontend/src/app/home/home-page.ts
frontend/src/app/home/home-page.spec.ts"
expect fail "Angular template change without spec" "frontend/src/app/home/home-page.html"
expect pass "Angular template change with spec" "frontend/src/app/home/home-page.html
frontend/src/app/home/home-page.spec.ts"
expect pass "Only a spec changed" "frontend/src/app/home/home-page.spec.ts"
expect pass "Docs and config only" "docs/Backlogs/ProductBacklog.md
backend/src/main/resources/application.properties
frontend/src/styles.css"
expect pass "Index page is not a component template" "frontend/src/index.html"
expect pass "Nothing changed" ""

if [ "$failures" -gt 0 ]; then
  echo "$failures test(s) failed"
  exit 1
fi
echo "all tests passed"
