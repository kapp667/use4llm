#!/usr/bin/env bash
# Journey: features/lock-integrity.md#stale-module-lock
# Claim: MODULE.bazel changed with MODULE.bazel.lock stale: exit 48 under --lockfile_mode=error; a python_version change passes the flag but buildgen check names stale MODULE.bazel (C10).
# Usage: CHECKOUT=<committed checkout> lock-stale-module-lock.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib.sh"
setup
# part 1: a bazel_dep version changes (rules_python 2.2.0 to 2.1.0, a release whose MODULE.bazel exists on the BCR)
sed -i 's/\(name = "rules_python", version = \)"2\.2\.0"/\1"2.1.0"/' "$TREE/MODULE.bazel"
changed
commit_fault
run bz build --config=ci //tools/buildgen:buildgen
expect_rc 48 "bazel_dep changed, lock stale"
expect_text 'Missing checksum for registry file'
expect_text 'not permitted with --lockfile_mode=error'
ok "the build exits 48 and names the stale lock"
restore
# part 2: the python_version of the toolchain extension changes; the lock check passes, buildgen check catches it
sed -i 's/python_version = "3\.12"/python_version = "3.11"/' "$TREE/MODULE.bazel"
changed
commit_fault
run bz build --config=ci //tools/buildgen:buildgen; expect_rc 0 "python_version change under --lockfile_mode=error"
ok "a reproducible-extension change passes the flag"
check; expect_rc 1 "check after the python_version change"
expect_text '^buildgen check: stale: MODULE.bazel'
ok "buildgen check names stale: MODULE.bazel"
restore
check; expect_rc 0 "check after restoring"; ok "restored tree passes"
echo "PASS: lock-stale-module-lock"
