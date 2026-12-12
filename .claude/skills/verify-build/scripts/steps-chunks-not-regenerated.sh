#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/steps-chunks.md#chunks-not-regenerated
# Claim: A3: chunks.tsv edited without regeneration fails buildgen check naming prototypes/use-to-tla/ci/BUILD.bazel
# Usage: CHECKOUT=<committed checkout> steps-chunks-not-regenerated.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u5.sh"
setup

check; expect_rc 0 "control: clean tree passes buildgen check"; ok "control: buildgen check passes"
plant_fn chunks_range_edited
check; expect_rc 1 "buildgen check on a stale chunk file"
expect_text 'buildgen check: stale: prototypes/use-to-tla/ci/BUILD\.bazel'
ok "refused"
echo "PASS: steps-chunks-not-regenerated"
