#!/usr/bin/env bash
# Journey: features/error-prone.md#plugin-argument-removed
# Claim: A13a: TlaPlugin built without the plugin argument fails ep_aquery naming the target
# Usage: CHECKOUT=<committed checkout> ep-aquery-no-plugin.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
build_ok //plugins/TlaPlugin:TlaPlugin
sed -i "/'-Xplugin:ErrorProne/d" "$TREE/plugins/TlaPlugin/BUILD.bazel"
changed; commit_fault
ep_aquery; expect_rc 1 "ep_aquery"; expect_text '//plugins/TlaPlugin:TlaPlugin: ep_on action carries no -Xplugin:ErrorProne'
ok "ep_aquery names the target"
restore
ep_aquery; expect_rc 0 "ep_aquery on the clean tree"
echo "PASS: ep-aquery-no-plugin"
