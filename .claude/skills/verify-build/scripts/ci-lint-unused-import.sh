#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/ci-checks.md#lint-ruff
# Claim: A10: ci/x.py with an unused import fails //ci:lint_test with F401
# Usage: CHECKOUT=<committed checkout> ci-lint-unused-import.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

ctest_ok //ci:lint_test
plant6 unused_import
ctest_fails //ci:lint_test "F401"
ok "refused"
echo "PASS: ci-lint-unused-import"
