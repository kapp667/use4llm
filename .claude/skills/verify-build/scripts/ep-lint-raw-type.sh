#!/usr/bin/env bash
# Journey: features/error-prone.md#raw-type
# Claim: A9: a raw type in TlaPlugin fails the build under -Xlint:all -Werror
# Usage: CHECKOUT=<committed checkout> ep-lint-raw-type.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
build_ok //plugins/TlaPlugin:TlaPlugin
mkdir -p "$TREE/$JAVA_MAIN/core"
printf '%s\n' 'package org.tzi.use.tla.core;' '' 'public final class RawProbe {' '  private RawProbe() {}' '' '  static java.util.List<?> m() {' \
  '    java.util.List l = new java.util.ArrayList<String>();' '    return l;' '  }' '}' > "$TREE/$JAVA_MAIN/core/RawProbe.java"
changed; commit_fault
build_fails //plugins/TlaPlugin:TlaPlugin 'RawProbe.java:7: error: \[rawtypes\] found raw type' 'warnings found and -Werror specified'
ok "raw type refused"
restore
build_ok //plugins/TlaPlugin:TlaPlugin
echo "PASS: ep-lint-raw-type"
