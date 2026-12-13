#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/ci-checks.md#lint-shellcheck
# Claim: A10: ci/x.sh with an unquoted $1 fails //ci:lint_test with SC2086
# Usage: CHECKOUT=<committed checkout> ci-lint-unquoted-arg.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

ctest_ok //ci:lint_test
plant6 unquoted_arg
ctest_fails //ci:lint_test "SC2086"
ok "refused"
echo "PASS: ci-lint-unquoted-arg"
