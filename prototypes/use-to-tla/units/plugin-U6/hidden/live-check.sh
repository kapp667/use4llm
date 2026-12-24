#!/bin/bash
# live-check.sh <checkout> <tlc_jar>
# U6 live line: u9a-locked.use, then `tla -check out`. Pass: no Error line, out/Locked.tla and Locked.cfg stay,
# and TLC with one worker on them reports "No error has been found" with 17 distinct states.
# Public journey: .claude/skills/verify-tla-plugin/journeys/process-lowered
# Set BAZEL to a bazel command with startup options to use another output base.
set -u
C=$(cd "$1" && pwd); TLC=$(readlink -f "$2"); B=${BAZEL:-bazel}
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
(cd "$C" && $B build //use-assembly:use_home > "$W/build.log" 2>&1) || { echo "FAIL live-check: build"; tail -5 "$W/build.log"; exit 1; }
H=$(cd "$C" && readlink -f bazel-bin/use-assembly/use_home)
cp "$C/p2p/tla-plugin/handover/models/b/u9a-locked.use" "$W/model.use"
printf 'tla -check -tlc %s out\nexit\n' "$TLC" > "$W/script.cmd"
(cd "$W" && timeout 300 java -jar "$H/lib/use-gui.jar" -H="$H" -nogui -nr model.use script.cmd > shell.txt 2>&1)
grep "^Error" "$W/shell.txt" && { echo "FAIL live-check: the tla command printed an error"; exit 1; }
[ -f "$W/out/Locked.tla" ] && [ -f "$W/out/Locked.cfg" ] || { echo "FAIL live-check: out/Locked.tla or out/Locked.cfg missing"; exit 1; }
(cd "$W/out" && timeout 300 java -cp "$TLC" tlc2.TLC -workers 1 -metadir "$W/meta" -config Locked.cfg Locked > "$W/tlc.txt" 2>&1)
grep -q "No error has been found" "$W/tlc.txt" || { echo "FAIL live-check: TLC verdict"; grep "^Error" "$W/tlc.txt"; exit 1; }
grep -q " 17 distinct states found" "$W/tlc.txt" || { echo "FAIL live-check: state count"; grep "distinct states" "$W/tlc.txt"; exit 1; }
echo "PASS live-check: NoError, 17 distinct states"
