#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/prototype-ci.md#use-home-dropped
# Claim: B5: tla_ci_test without //use-assembly:use_home in data fails before any step with 'missing input:' and a use-core-7.5.0.jar path, with no mvn call
# Usage: CHECKOUT=<committed checkout> ci-use-home-dropped.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u5.sh"
setup

ctest_ok $CI_TEST
plant_fn use_home_dropped
ctest_fails $CI_TEST 'missing input: .*use-core-7\.5\.0\.jar'
reject_text '\bmvn\b'
reject_text '^PASS '
ok "refused"
echo "PASS: ci-use-home-dropped"
