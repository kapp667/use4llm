#!/bin/bash
# run.sh <worktree> : builds USE from the worktree and runs end-to-end cases through the real shell.
WT=$1; HD="$(cd "$(dirname "$0")" && pwd)"; EV="$HD/../claims"
source $SCRATCH/s3env.sh
(cd "$WT" && bazel build //use-assembly:use_home >/tmp/h-build.log 2>&1) || { echo "BUILD FAILED"; tail -20 /tmp/h-build.log; echo "SOME FAIL"; exit 1; }
JAR="$WT/bazel-bin/use-assembly/use_home/lib/use-gui.jar"; ok=1
python3 -I "$HD/h-check.py" "$JAR" "$USE_RELEASE" "$HD" || ok=0
E=$(bash "$EV/enum.sh" "$JAR" 2>/dev/null | grep '^distinct' | tr '\n' ' ')
if [ "$E" = "distinct: 7 distinct: 3 " ]; then echo "PASS enumeration-7-and-3"; else echo "FAIL enumeration-7-and-3 | $E"; ok=0; fi
[ $ok = 1 ] && echo "ALL PASS" || echo "SOME FAIL"
[ $ok = 1 ]
