#!/usr/bin/env bash
# Journey: features/error-prone.md#planted-unused-local
# Claim: A8: a planted unused local fails the TlaPlugin build with [UnusedVariable]
# Usage: CHECKOUT=<committed checkout> ep-unused-local.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
build_ok //plugins/TlaPlugin:TlaPlugin
cp "$TREE/plugins/TlaPlugin/src/test/planted/errorprone/org/tzi/use/tla/core/UnusedLocal.java" "$TREE/$JAVA_MAIN/core/"
changed; commit_fault
build_fails //plugins/TlaPlugin:TlaPlugin 'UnusedLocal.java:6: error: \[UnusedVariable\] The local variable .x. is never read'
ok "unused local: refused as stated"
restore
build_ok //plugins/TlaPlugin:TlaPlugin
echo "PASS: ep-unused-local"
