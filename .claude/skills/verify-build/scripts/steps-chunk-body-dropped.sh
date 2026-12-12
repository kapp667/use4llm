#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/steps-chunks.md#body-dropped
# Claim: A6: a body that belongs to no chunk fails chunk_coverage_test with 'missing 1 (19..19)'
# Usage: CHECKOUT=<committed checkout> steps-chunk-body-dropped.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u5.sh"
setup

ctest_ok $COVERAGE
plant_fn chunk_body_dropped
regen
ctest_fails $COVERAGE 'bodies: 279' 'missing 1 \(19\.\.19\)' 'FAIL: the chunks do not cover each body once'
ok "refused"
echo "PASS: steps-chunk-body-dropped"
