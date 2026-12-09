#!/usr/bin/env bash
# The live check of U3: probe-constants.use with N = 3 and K = Set{1, 2}, then `tla -check out` in the real USE shell
# with the plugin jar. Passes only on NoError with the reachable values of n equal to {0, 1, 2, 3}.
# Public journey: .claude/skills/verify-tla-plugin/journeys/constants-check-passes
# Usage: live-check.sh <USE home> <TlaPlugin.jar> <tla2tools.jar> <work dir>
set -uo pipefail
USE_HOME=$(cd "$1" && pwd); PLUGIN=$(realpath "$2"); TLC=$(realpath "$3"); WORK=$(mkdir -p "$4" && cd "$4" && pwd)
HERE=$(cd "$(dirname "$0")" && pwd)
rm -rf "$WORK/home" "$WORK/run" && mkdir -p "$WORK/home/lib/plugins" "$WORK/run"
for p in "$USE_HOME"/*; do [ "$(basename "$p")" = lib ] || ln -s "$p" "$WORK/home/$(basename "$p")"; done
for p in "$USE_HOME"/lib/*; do [ "$(basename "$p")" = plugins ] || ln -s "$p" "$WORK/home/lib/$(basename "$p")"; done
cp "$PLUGIN" "$WORK/home/lib/plugins/TlaPlugin.jar"
sed "s#@TLC@#$TLC#" "$HERE/probe-constants.cmd" > "$WORK/run/cmds.cmd"
cd "$WORK/run"
java -jar "$USE_HOME/lib/use-gui.jar" -H="$WORK/home" -nogui -nr "$HERE/probe-constants.use" cmds.cmd < /dev/null > use.out 2>&1
if grep -q 'tla: [A-Z_]* ' use.out; then echo "FAIL: the shell refused:"; grep 'tla: [A-Z_]* ' use.out; exit 1; fi
if [ ! -f out/ConstProbe.tla ] || [ ! -f out/ConstProbe.cfg ]; then echo "FAIL: no spec written"; exit 1; fi
(cd out && java -cp "$TLC" tlc2.TLC -workers 1 -metadir "$WORK/meta" -dump states.txt ConstProbe > tlc.out 2>&1)
if ! grep -q 'No error has been found' out/tlc.out; then echo "FAIL: TLC did not report NoError"; tail -5 out/tlc.out; exit 1; fi
python3 - <<'PY'
import re, sys
text = open("out/states.txt.dump").read()
values = set(int(x) for x in re.findall(r"Counter_n = \(Counter_1 :> (-?\d+)\)", text))
if values != {0, 1, 2, 3}:
    print("FAIL: reachable n =", sorted(values)); sys.exit(1)
print("PASS: NoError and reachable n = {0, 1, 2, 3}")
PY
