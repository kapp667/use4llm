#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/tests.md#test-only-skew
# Claim: B7: a jar added to classpath.test of use-skill-checks fails its policy target with the diff line of module_policy (b)
# Usage: CHECKOUT=<committed checkout> tests-test-only-skew.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u3.sh"
setup

build_ok //plugins/use-skill-checks:policy
python3 - "$TREE/build/model.toml" <<PY
import re, sys
p = sys.argv[1]; s = open(p).read()
i = s.index("path = \"plugins/use-skill-checks\"")
j = s.index("\"test\" = [", i)
k = j + len("\"test\" = [")
open(p, "w").write(s[:k] + "\"junit:junit:4.13.2\", " + s[k:])
PY
changed; regen; commit_fault
build_fails //plugins/use-skill-checks:policy "junit:junit"
ok "refused naming the coordinate"
echo "PASS: tests-test-only-skew"
