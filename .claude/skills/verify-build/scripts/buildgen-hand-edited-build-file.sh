#!/usr/bin/env bash
# Journey: features/buildgen-audit.md#hand-edited-build-file
# Claim: A generated BUILD.bazel edited by hand fails buildgen check as stale (B21).
# Usage: CHECKOUT=<committed checkout> buildgen-hand-edited-build-file.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib.sh"
setup
check; expect_rc 0 "clean U1 tree: check"; ok "clean tree passes"
echo "# edited by hand" >> "$TREE/use-core/BUILD.bazel"
commit_fault
check; expect_rc 1 "check after the fault"
expect_text '^buildgen check: stale: use-core/BUILD.bazel'
ok "check refuses with stale: use-core/BUILD.bazel"
restore
check; expect_rc 0 "check after restoring"; ok "restored tree passes"
echo "PASS: buildgen-hand-edited-build-file"
