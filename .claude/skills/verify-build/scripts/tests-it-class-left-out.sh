#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/tests.md#it-class-left-out
# Claim: C10: a tracked *IT.java that the it suite no longer selects is refused by the generator naming the class
# Usage: CHECKOUT=<committed checkout> tests-it-class-left-out.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u3.sh"
setup

sed -i "1,15s/\"it\" = { \"includes\" = \[[^]]*\]/\"it\" = { \"includes\" = []/" "$TREE/build/model.toml"
changed
run bz run --config=ci //tools/buildgen; expect_rc 2 "generator refuses"
expect_text "OCLExpressionIT"
ok "refused naming the class"
echo "PASS: tests-it-class-left-out"
