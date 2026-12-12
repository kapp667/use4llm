#!/usr/bin/env bash
# Journey: features/buildgen-audit.md#script-without-target
# The planted script is tools/foo.sh: at U1 the model defers ci/** to U6 with an [[uncovered]] row, so ci/foo.sh is owned by that row.
# Claim: A script that no target owns fails buildgen check as uncovered-source (B24).
# Usage: CHECKOUT=<committed checkout> buildgen-script-without-target.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib.sh"
setup
check; expect_rc 0 "clean U1 tree: check"; ok "clean tree passes"
printf "#!/bin/sh\n" > "$TREE/tools/foo.sh"
commit_fault
check; expect_rc 1 "check after the fault"
expect_text '^buildgen check: uncovered-source: tools/foo.sh'
ok "check refuses with uncovered-source: tools/foo.sh"
restore
check; expect_rc 0 "check after restoring"; ok "restored tree passes"
echo "PASS: buildgen-script-without-target"
