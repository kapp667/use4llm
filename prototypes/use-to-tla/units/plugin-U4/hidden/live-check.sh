#!/bin/bash
# Hidden live check of U4: e1-counter.use, then `tla -check out`. Pass: no error line, the spec is left in out/,
# and TLC on it says "No error has been found" with 4 distinct states.
# Public journey: .claude/skills/verify-tla-plugin/journeys/property-violated
# usage: live-check.sh <checkout> <tlc_jar>   (the checkout's //use-assembly:use_home must be built)
set -u
C=$1; TLC=$2; UH=$C/bazel-bin/use-assembly/use_home; W=$(mktemp -d); trap 'rm -rf $W' EXIT
cp $C/p2p/tla-plugin/handover/models/b/e1-counter.use $W/
printf 'tla -check -tlc %s %s/out\nexit\n' "$TLC" "$W" > $W/s.cmd
java -jar $UH/lib/use-gui.jar -H=$UH -nogui -nr $W/e1-counter.use $W/s.cmd > $W/use.log 2>&1
if grep -q "^Error:" $W/use.log || [ ! -f $W/out/Counter.tla ]; then grep "^Error:" $W/use.log; echo "FAIL live-check: plugin"; exit 1; fi
(cd $W/out && java -XX:+UseParallelGC -cp "$TLC" tlc2.TLC -workers 1 -metadir $W/meta -config Counter.cfg Counter) > $W/tlc.log 2>&1
if grep -q "No error has been found" $W/tlc.log && grep -q " 4 distinct states found, 0 states left" $W/tlc.log; then echo "PASS live-check"; exit 0; fi
tail -5 $W/tlc.log; echo "FAIL live-check: TLC"; exit 1
