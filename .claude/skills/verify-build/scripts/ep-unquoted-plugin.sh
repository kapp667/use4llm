#!/usr/bin/env bash
# Journey: features/error-prone.md#unquoted-plugin
# Claim: A6 under the full JavaBuilder: the planted source is refused with the plugin argument quoted, as generated, and unquoted.
# The Vanilla builder compiled it when unquoted: Bazel split the argument and the builder dropped the flags.
# Usage: CHECKOUT=<committed checkout> ep-unquoted-plugin.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
sed -i "s/\"'-Xplugin:ErrorProne \(.*\)'\"/\"-Xplugin:ErrorProne \1\"/" "$TREE/plugins/TlaPlugin/BUILD.bazel"
cp "$TREE/plugins/TlaPlugin/src/test/planted/errorprone/org/tzi/use/tla/core/DropsResult.java" "$TREE/$JAVA_MAIN/core/"
changed; commit_fault
build_fails //plugins/TlaPlugin:TlaPlugin 'DropsResult.java:6: error: \[CheckReturnValue\]'
ok "unquoted: planted source refused"
restore
cp "$TREE/plugins/TlaPlugin/src/test/planted/errorprone/org/tzi/use/tla/core/DropsResult.java" "$TREE/$JAVA_MAIN/core/"
build_fails //plugins/TlaPlugin:TlaPlugin 'DropsResult.java:6: error: \[CheckReturnValue\]'
ok "quoted: planted source refused"
echo "PASS: ep-unquoted-plugin"
