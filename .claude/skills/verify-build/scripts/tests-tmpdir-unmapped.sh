#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/tests.md#tmpdir-unmapped
# Claim: B10: TMPDIR=target left unmapped makes a TlaPlugin it target fail (measured: NoSuchFileException: target/...)
# Usage: CHECKOUT=<committed checkout> tests-tmpdir-unmapped.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u3.sh"
setup

test_ok //plugins/TlaPlugin:it_TlaCommandTest
# Measured: TMPDIR alone is not read by this test, so the fault is the whole B1 mapping left out: the three
# values that Maven gave as `target` (TMPDIR, java.io.tmpdir, tla.work) stay unmapped, as relative paths
sed -i -e 's|"TMPDIR": "[^"]*"|"TMPDIR": "target"|' -e 's|"java.io.tmpdir": "[^"]*"|"java.io.tmpdir": "target"|' -e 's|"tla.work": "[^"]*"|"tla.work": "target/work"|' "$TREE/plugins/TlaPlugin/BUILD.bazel"
changed; commit_fault
test_fails //plugins/TlaPlugin:it_TlaCommandTest "NoSuchFileException: target/"
ok "refused"
echo "PASS: tests-tmpdir-unmapped"
