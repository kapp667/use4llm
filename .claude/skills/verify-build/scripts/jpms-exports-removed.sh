#!/usr/bin/env bash
# Journey: features/jpms.md#exports-removed
# Claim: B4: removing an exports line of use-core fails the use-gui build with the same file and line as Maven
# Usage: CHECKOUT=<committed checkout> jpms-exports-removed.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
build_ok //use-gui:use-gui
sed -i '/^ *exports org.tzi.use.uml.sys;/d' "$TREE/use-core/src/main/java/module-info.java"
changed; commit_fault
build_fails //use-gui:use-gui 'use-gui/src/main/java/org/tzi/use/gui/graphlayout/AllLayoutTypes.java:13: error: package org.tzi.use.uml.sys is not visible'
ok "exports removed: refused as stated"
restore
build_ok //use-gui:use-gui
echo "PASS: jpms-exports-removed"
