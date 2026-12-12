#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/tests.md#it-class-as-unit
# Claim: C9: a TlaPlugin it class given a unit target fails: system property tla.plugin.jar is not set
# Usage: CHECKOUT=<committed checkout> tests-it-class-as-unit.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u3.sh"
setup

test_ok //plugins/TlaPlugin:it_TlaCommandTest
python3 - "$TREE/plugins/TlaPlugin/BUILD.bazel" <<PY
import re, sys
p = sys.argv[1]; s = open(p).read()
m = re.search(r"junit5_test\(\n    name = \"it_TlaCommandTest\".*?\n\)\n", s, re.S)
blk = m.group(0).replace("it_TlaCommandTest", "unit_TlaCommandTest")
blk = "\n".join(l for l in blk.split("\n") if "tla.plugin.jar" not in l)
open(p, "w").write(s + "\n" + blk)
PY
changed; commit_fault
test_fails //plugins/TlaPlugin:unit_TlaCommandTest "tla\.plugin\.jar is not set"
ok "refused as stated"
echo "PASS: tests-it-class-as-unit"
