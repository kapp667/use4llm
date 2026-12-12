#!/usr/bin/env bash
# Journey: features/error-prone.md#unquoted-plugin
# Claim: A6: unquoted, the plugin argument is tokenized and the planted source compiles; quoted (as generated) it fails
# Usage: CHECKOUT=<committed checkout> ep-unquoted-plugin.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
sed -i "s/\"'-Xplugin:ErrorProne \(.*\)'\"/\"-Xplugin:ErrorProne \1\"/" "$TREE/plugins/TlaPlugin/BUILD.bazel"
cp "$TREE/plugins/TlaPlugin/src/test/planted/errorprone/org/tzi/use/tla/core/DropsResult.java" "$TREE/$JAVA_MAIN/core/"
changed; commit_fault
run bz build --config=ci //plugins/TlaPlugin:TlaPlugin; expect_rc 0 "unquoted form compiles the planted source (the silent failure the quotes prevent)"
ok "unquoted: planted source compiles"
restore
cp "$TREE/plugins/TlaPlugin/src/test/planted/errorprone/org/tzi/use/tla/core/DropsResult.java" "$TREE/$JAVA_MAIN/core/"
build_fails //plugins/TlaPlugin:TlaPlugin 'DropsResult.java:6: error: \[CheckReturnValue\]'
ok "quoted: planted source refused"
echo "PASS: ep-unquoted-plugin"
