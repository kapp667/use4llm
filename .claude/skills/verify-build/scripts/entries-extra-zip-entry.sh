#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/jar-entries.md#extra-zip-entry
# Claim: A12: one more file in the zip makes release_entries_test fail with extra use-7.5.0/extra.txt
# Usage: CHECKOUT=<committed checkout> entries-extra-zip-entry.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u4.sh"
setup

test_ok //use-assembly:release_entries_test
plant 'p="build/model.toml"; s=open(p).read()
n=s.replace("layout = [", "layout = [{ \"from\" = \"//use-assembly:check-plugins.sh\", \"to\" = \"extra.txt\" }, ", 1)
assert n!=s; open(p,"w").write(n)'
regen
test_fails //use-assembly:release_entries_test 'extra use-7\.5\.0/extra\.txt'
ok "refused"
echo "PASS: entries-extra-zip-entry"
