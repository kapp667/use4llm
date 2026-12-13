#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/version-skew.md#exclusion-removed
# Claim: C9: the *:* exclusion of use-skill-checks removed from the model fails module_policy (b) listing the extra coordinates
# Usage: CHECKOUT=<committed checkout> skew-exclusion-removed.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u3.sh"
setup
build_ok //plugins/use-skill-checks:policy
sed -i 's/, "exclusions" = \["\*:\*"\]//' "$TREE/build/model.toml"
changed
run bz run --config=ci //tools/buildgen; expect_rc 0 "regenerate"
commit_fault
build_fails //plugins/use-skill-checks:policy 'extra'
ok "refused as stated"
echo "PASS: skew-exclusion-removed"
