#!/usr/bin/env bash
# Journey: features/lock-integrity.md#version-edited
# Claim: A version edited by hand in a lock fails the build with an invalid signature (C11).
# Usage: CHECKOUT=<committed checkout> lock-version-edited.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib.sh"
setup
run bz build --config=ci //use-core:use-core; expect_rc 0 "clean tree: build"; ok "clean tree builds"
LOCK=$(lock_of_first_set)
sed -i '0,/"version": "[^"]*"/s//"version": "0.0.1-hand-edit"/' "$LOCK"
changed
commit_fault
run bz build --config=ci //use-core:use-core
[ "$RC" -ne 0 ] || die "the build passed with a hand-edited lock"
expect_text 'contains an invalid signature'
ok "build refuses the edited lock"
restore
run bz build --config=ci //use-core:use-core; expect_rc 0 "after restoring"; ok "restored lock builds"
echo "PASS: lock-version-edited"
