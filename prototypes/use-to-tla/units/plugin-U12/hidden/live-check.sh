#!/bin/bash
# Public journey: .claude/skills/verify-tla-plugin/journeys/map-checked
# Live check of U12: map.use, then tla -check. Pass: no error line and exit 0 under -q (TLC NoError), and TLC on the
# written spec reaches 12 distinct states over the variables Sys and Sys_pc, where Sys is fixed, so pc takes 12 values,
# the 12 states of the hand-written judge MapAttr.tla. Usage: live-check.sh <checkout> <tlc_jar>
C=$(cd "$1" && pwd); TLC=$2
UH=$C/bazel-bin/use-assembly/use_home; M=$C/p2p/tla-plugin/handover/models/a/map.use; J=$C/p2p/tla-plugin/handover/judges/a
W=$(mktemp -d); cd "$W" || exit 2
fail=0
printf 'tla -check -tlc %s out\n' "$TLC" > t.cmd
out=$(java -Djava.io.tmpdir="$W" -jar "$UH/lib/use-gui.jar" -H="$UH" -nogui -nr "$M" t.cmd < /dev/null 2>&1 | grep -v "Picked up")
echo "$out" | grep "tla:"
rm -rf out; java -Djava.io.tmpdir="$W" -jar "$UH/lib/use-gui.jar" -H="$UH" -nogui -nr -q "$M" t.cmd < /dev/null > /dev/null 2>&1; code=$?
echo "map: exit $code"; { [ $code -eq 0 ] && ! echo "$out" | grep -q "Error"; } || fail=1
tlc() { (cd "$1" && java -Djava.io.tmpdir="$W" -cp "$TLC" tlc2.TLC -workers 1 -metadir "$W/meta-$2" "$2" 2>&1 | grep -E "distinct states found|^Error"); }
if [ -f out/MapAttr.tla ]; then
  grep -q "^VARIABLES Sys, Sys_pc$" out/MapAttr.tla && echo "variables: Sys, Sys_pc" || { echo "variables: other"; fail=1; }
  gen=$(tlc out MapAttr); echo "generated: $gen"; echo "$gen" | grep -q " 12 distinct states found" || fail=1
else
  echo "no out/MapAttr.tla"; fail=1
fi
mkdir judge && cp "$J/MapAttr.tla" "$J/MapAttr.cfg" judge/
jud=$(tlc judge MapAttr); echo "judge: $jud"; echo "$jud" | grep -q " 12 distinct states found" || fail=1
cd / && rm -rf "$W"; [ $fail -eq 0 ] && echo "LIVE PASS" || echo "LIVE FAIL"; exit $fail
