#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/jar-entries.md#optional-dep
# Claim: A16: use-core's jdt annotation dependency without optional leaks org/eclipse/jdt into use-gui.jar and release_entries_test fails
# Usage: CHECKOUT=<committed checkout> entries-optional-dep-leaks.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u4.sh"
setup

test_ok //use-assembly:release_entries_test
plant 'import re
p="build/model.toml"; s=open(p).read()
n=re.sub(r"(\"org\.eclipse\.jdt:org\.eclipse\.jdt\.annotation\"[^{}]*?),?\s*\"?optional\"?\s*=\s*true", r"\1", s, count=1)
assert n!=s; open(p,"w").write(n)'
regen
test_fails //use-assembly:release_entries_test 'use-gui\.jar: extra org/eclipse/jdt'
ok "refused"
echo "PASS: entries-optional-dep-leaks"
