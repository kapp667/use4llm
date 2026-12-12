#!/usr/bin/env bash
# Journey: features/error-prone.md#jvm-opts-empty
# Claim: A10: without the javac exports in jvm_opts, Error Prone cannot load and the build fails
# Usage: CHECKOUT=<committed checkout> ep-jvm-opts-empty.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
build_ok //plugins/TlaPlugin:TlaPlugin
perl -0pi -e 's/jvm_opts = \[.*?\],/jvm_opts = [],/s' "$TREE/build/java/BUILD.bazel"
changed; commit_fault
build_fails //plugins/TlaPlugin:TlaPlugin 'IllegalAccessError'
ok "empty jvm_opts refused"
restore
build_ok //plugins/TlaPlugin:TlaPlugin
echo "PASS: ep-jvm-opts-empty"
