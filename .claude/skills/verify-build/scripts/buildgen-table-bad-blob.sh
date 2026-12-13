#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/buildgen-audit.md#upstream-pom-row
# Claim: U7 A3: a row of the upstream_pom table whose value is no blob sha fails buildgen with upstream_pom[<path>]: expected a git blob sha
# Usage: CHECKOUT=<committed checkout> buildgen-table-bad-blob.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u7.sh"
setup

run bz run --config=ci //tools/buildgen -- check; reap; expect_rc 0 "control: clean tree"; ok "control"
plant7 bad_blob
run bz run --config=ci //tools/buildgen -- check; reap; expect_rc 2 "fault: a row that is no blob sha"
expect_text '^buildgen: refused: upstream_pom\[use-gui/pom\.xml\]: expected a git blob sha$'
ok "refused"
echo "PASS: buildgen-table-bad-blob"
