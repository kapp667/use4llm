#!/usr/bin/env bash
# Journey: features/error-prone.md#planted-dropped-result
# Claim: A7: a planted dropped result fails the TlaPlugin build with [CheckReturnValue]
# Usage: CHECKOUT=<committed checkout> ep-dropped-result.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
build_ok //plugins/TlaPlugin:TlaPlugin
cp "$TREE/plugins/TlaPlugin/src/test/planted/errorprone/org/tzi/use/tla/core/DropsResult.java" "$TREE/$JAVA_MAIN/core/"
changed; commit_fault
build_fails //plugins/TlaPlugin:TlaPlugin 'DropsResult.java:6: error: \[CheckReturnValue\] The result of'
ok "dropped result: refused as stated"
restore
build_ok //plugins/TlaPlugin:TlaPlugin
echo "PASS: ep-dropped-result"
