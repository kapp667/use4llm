#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/steps-chunks.md#body-repeated
# Claim: A7: a body in two chunks fails chunk_coverage_test with 'repeated 1'
# Usage: CHECKOUT=<committed checkout> steps-chunk-body-repeated.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u5.sh"
setup

ctest_ok $COVERAGE
plant_fn chunk_body_repeated
regen
ctest_fails $COVERAGE 'repeated 1' 'FAIL: the chunks do not cover each body once'
ok "refused"
echo "PASS: steps-chunk-body-repeated"
