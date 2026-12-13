#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/ci-checks.md#actionlint
# Claim: A11: runs-on: ubuntu-latst fails //ci:actionlint_test with the unknown label
# Usage: CHECKOUT=<committed checkout> ci-actionlint-bad-label.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

ctest_ok //ci:actionlint_test
plant6 bad_runs_on
ctest_fails //ci:actionlint_test "label \"ubuntu-latst\" is unknown"
ok "refused"
echo "PASS: ci-actionlint-bad-label"
