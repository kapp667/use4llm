#!/usr/bin/env bash
# Journey: features/checkstyle.md#planted-violation
# Claim: C4: a planted Checkstyle violation fails the TlaPlugin policy target
# Usage: CHECKOUT=<committed checkout> checkstyle-planted-violation.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
build_ok //plugins/TlaPlugin:policy
cp "$TREE/plugins/TlaPlugin/src/test/planted/checkstyle/Suppressed.java" "$TREE/$JAVA_MAIN/api/"
changed; commit_fault
build_fails //plugins/TlaPlugin:policy "Suppressed.java:8:27: The warning 'unchecked' cannot be suppressed at this location. \[SuppressWarnings\]" 'Checkstyle ends with 1 errors'
ok "refused as stated"
restore
build_ok //plugins/TlaPlugin:policy
echo "PASS: checkstyle-planted-violation"
