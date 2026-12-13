#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/jar-entries.md#bin-use-mode
# Claim: A13: bin/use at mode 0644 makes release_entries_test fail naming bin/use and its mode
# Usage: CHECKOUT=<committed checkout> entries-bin-use-mode.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u4.sh"
setup

test_ok //use-assembly:release_entries_test
plant 'import re
p="build/model.toml"; s=open(p).read()
def fix(m):
    row=m.group(0)
    return row.replace("0755","0644") if re.search(r"\"?to\"?\s*=\s*\"bin/use\"", row) else row
n=re.sub(r"\{[^{}]*\}", fix, s)
assert n!=s; open(p,"w").write(n)'
regen
test_fails //use-assembly:release_entries_test 'use-7\.5\.0/bin/use: mode 0644, want 0755'
ok "refused"
echo "PASS: entries-bin-use-mode"
