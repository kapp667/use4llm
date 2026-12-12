#!/usr/bin/env bash
# Journey: features/jpms.md#module-info-class-at-root
# Claim: B6: use-core and use-gui jars hold module-info.class at the root
# Usage: CHECKOUT=<committed checkout> jpms-descriptor-in-jar.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
build_ok //use-core:use-core //use-gui:use-gui
BIN=$(bz info --config=ci bazel-bin 2>/dev/null)
for j in use-core/libuse-core.jar use-gui/libuse-gui.jar; do
  unzip -Z1 "$BIN/$j" | grep -qx 'module-info.class' || die "$j has no module-info.class at the root"
done
ok "module-info.class at the jar root"
echo "PASS: jpms-descriptor-in-jar"
