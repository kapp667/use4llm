#!/usr/bin/env bash
# Journey: features/error-prone.md#default-builder
# Claim: A13c: the default JavaBuilder restored fails ep_aquery naming the builder
# Usage: CHECKOUT=<committed checkout> ep-aquery-default-builder.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
sed -i 's/VANILLA_TOOLCHAIN_CONFIGURATION/DEFAULT_TOOLCHAIN_CONFIGURATION/g' "$TREE/build/java/BUILD.bazel"
changed; commit_fault
run bz build --config=ci //plugins/TlaPlugin:TlaPlugin   # may pass or fail; the check below is the verdict
ep_aquery; expect_rc 1 "ep_aquery"; expect_text '(^|[^a-zA-Z])JavaBuilder_deploy\.jar'
ok "ep_aquery names the builder"
restore
ep_aquery; expect_rc 0 "ep_aquery on the clean tree"
echo "PASS: ep-aquery-default-builder"
