#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/steps-chunks.md#broken-step-semantics
# Claim: A13: a plugin whose if lowering is wrong makes chunk_1 (bodies 20 to 39, the first with an if) fail with a finding line that names a body op<i> [...] and the USE and TLC states
# Usage: CHECKOUT=<committed checkout> steps-broken-step-semantics.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u5.sh"
setup
CHUNK1=//prototypes/use-to-tla/ci:chunk_1

ctest_ok $CHUNK1
plant_fn emitter_if_takes_else
ctest_fails $CHUNK1 '^ *op[0-9]+ \[.*USE ends in .*TLC gives'
reject_text '^PASS '
ok "refused"
echo "PASS: steps-broken-step-semantics"
