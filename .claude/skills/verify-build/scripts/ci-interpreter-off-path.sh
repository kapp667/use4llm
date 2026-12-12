#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/prototype-ci.md#interpreter-path-removed
# Claim: B7: a launcher PATH without the interpreter folder fails tla_ci_test at step decision_rates with exit 127 under the CI PATH
# Usage: CHECKOUT=<committed checkout> ci-interpreter-off-path.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u5.sh"
setup

ctest_ok $CI_TEST
plant_fn interpreter_off_path
ctest_fails $CI_TEST 'FAIL decision_rates \(exit 127' 'python3.*(not found|No such file)'
ok "refused"
echo "PASS: ci-interpreter-off-path"
