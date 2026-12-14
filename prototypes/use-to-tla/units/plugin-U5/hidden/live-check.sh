#!/bin/bash
# Hidden live check of U5: u8-loop.use, then `tla -check out`. Pass: no error line, the spec is left in out/,
# TLC on it says "No error has been found", and its states, projected on (n, got, puts, started) of the
# Buf object once it exists, are the 13 projected states of the hand-written judge judges/b/u8/Loop.tla.
# Public journey: .claude/skills/verify-tla-plugin/journeys/labelled-body-lowered
# usage: live-check.sh <checkout> <tlc_jar>   (the checkout's //use-assembly:use_home must be built)
set -u
C=$1; TLC=$2; UH=$C/bazel-bin/use-assembly/use_home; W=$(mktemp -d); trap 'rm -rf $W' EXIT
JUDGE='0 0 0 0;0 0 0 1;0 1 1 1;0 2 2 1;1 0 1 0;1 0 1 1;1 1 2 1;1 2 3 1;2 0 2 0;2 0 2 1;2 1 3 1;3 0 3 0;3 0 3 1;'
cp $C/p2p/tla-plugin/handover/models/b/u8-loop.use $W/
printf 'tla -check -tlc %s %s/out\nexit\n' "$TLC" "$W" > $W/s.cmd
java -jar $UH/lib/use-gui.jar -H=$UH -nogui -nr $W/u8-loop.use $W/s.cmd > $W/use.log 2>&1
if grep -q "^Error:" $W/use.log || [ ! -f $W/out/LoopToy.tla ]; then grep "^Error:" $W/use.log; echo "FAIL live-check: plugin"; exit 1; fi
(cd $W/out && java -XX:+UseParallelGC -cp "$TLC" tlc2.TLC -workers 1 -metadir $W/meta -dump $W/states -config LoopToy.cfg LoopToy) > $W/tlc.log 2>&1
if ! grep -q "No error has been found" $W/tlc.log; then tail -5 $W/tlc.log; echo "FAIL live-check: TLC"; exit 1; fi
GOT=$(python3 -I - $W/states.dump <<'PY'
import re, sys
rows, st = set(), None
def flush(st):
    if st and st.get('Buf') != '{}':
        rows.add(' '.join(re.search(r':> (-?\d+|Undef)', st['Buf_' + a]).group(1) for a in ('n', 'got', 'puts', 'started')))
for line in open(sys.argv[1]):
    if line.startswith('State '):
        flush(st); st = {}
    elif st is not None and line.startswith('/\\ '):
        k, v = line[3:].strip().split(' = ', 1); st[k] = v
flush(st)
print(';'.join(sorted(rows)) + ';')
PY
)
if [ "$GOT" = "$JUDGE" ]; then echo "PASS live-check"; exit 0; fi
echo "projected: $GOT"; echo "judge:     $JUDGE"; echo "FAIL live-check: states"; exit 1
