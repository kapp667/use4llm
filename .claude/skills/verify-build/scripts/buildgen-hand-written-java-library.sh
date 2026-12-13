#!/usr/bin/env bash
# Journey: features/buildgen-audit.md#hand-written-java-library
# Claim: A hand-written java_library in a new package fails buildgen check as unowned-build-file (B23).
# Usage: CHECKOUT=<committed checkout> buildgen-hand-written-java-library.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib.sh"
setup
check; expect_rc 0 "clean U1 tree: check"; ok "clean tree passes"
mkdir -p "$TREE/newpkg" && printf "java_library(name = \"x\", srcs = [\"X.java\"])\n" > "$TREE/newpkg/BUILD.bazel"
commit_fault
check; expect_rc 1 "check after the fault"
expect_text '^buildgen check: unowned-build-file: newpkg/BUILD.bazel'
ok "check refuses with unowned-build-file: newpkg/BUILD.bazel"
restore
check; expect_rc 0 "check after restoring"; ok "restored tree passes"
echo "PASS: buildgen-hand-written-java-library"
