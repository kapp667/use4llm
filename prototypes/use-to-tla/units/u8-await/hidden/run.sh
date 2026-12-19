#!/bin/bash
# run.sh <worktree>: builds USE from the worktree and runs end-to-end cases.
WT=$1
H=$(cd "$(dirname "$0")" && pwd)
MV_CACHE=${MV_CACHE:-$HOME/.cache/use4llm-gate}
T=$(mktemp -d)
(cd "$WT" && bazel build //use-assembly:use_home) >"$T/build.log" 2>&1 || { echo "BUILD FAILED"; tail -20 "$T/build.log"; exit 2; }
JAR=$WT/bazel-bin/use-assembly/use_home/lib/use-gui.jar
use() { java -jar "$JAR" -H=$MV_CACHE/use/use-7.5.0 -nogui -nr "$@" </dev/null 2>&1 | grep -v '^Picked up '; }
bad=0
ok() { echo "PASS $1"; }
no() { echo "FAIL $1"; bad=1; }

# control: top-level await, passes before the change
use $H/ctl.use $H/ctl.cmd >$T/ctl.out
if grep -q 'Call 1 !q.ctl() blocked at await' $T/ctl.out && grep -q 'Call 1 !q.ctl() finished.' $T/ctl.out && grep -q -- '-> 0 : Integer' $T/ctl.out; then ok control-top-level; else no control-top-level; fi

# awaits at three depths in one body: while, if, else-block with a declaration
sed "s#@OUT@#$T/w.soil#" $H/deep.cmd >$T/deep.cmd
use $H/hid.use $T/deep.cmd >$T/deep.out
b=$(grep -c 'Call 1 !q.deep() blocked at await' $T/deep.out)
s=$(grep -c 'Call 1 !q.deep() is still blocked' $T/deep.out)
f=$(grep -c 'Call 1 !q.deep() finished.' $T/deep.out)
if [ "$b" = 2 ] && [ "$s" = 1 ] && [ "$f" = 1 ] && grep -q -- '-> 0 : Integer' $T/deep.out && grep -q -- '-> 1 : Integer' $T/deep.out; then ok deep-await-steps; else no "deep-await-steps (blocked=$b still=$s finished=$f)"; fi

# an await that already holds does not block
use $H/hid.use $H/early.cmd >$T/early.out
if ! grep -q 'blocked at await' $T/early.out && grep -q -- '-> 5 : Integer' $T/early.out && grep -q 'No blocked calls.' $T/early.out; then ok await-already-true; else no await-already-true; fi

# write records each resume, and the replay gives the same run
if [ -f $T/w.soil ] && [ "$(grep -c '^resume 1$' $T/w.soil)" = 2 ] && ! grep -q '^!resume' $T/w.soil; then ok write-records-resumes; else no write-records-resumes; fi
if [ -f $T/w.soil ]; then
  printf '?q.n\n?q.log\nresume\nexit\n' >$T/tail.txt
  cat $T/w.soil $T/tail.txt >$T/replay.cmd
  use $H/hid.use $T/replay.cmd >$T/replay.out
  if ! grep -q '^Error' $T/replay.out && grep -q -- '-> 0 : Integer' $T/replay.out && grep -q -- '-> 1 : Integer' $T/replay.out && grep -q 'No blocked calls.' $T/replay.out; then ok replay-same-state; else no replay-same-state; fi
else no replay-same-state; fi

# an await in a for body is refused with its own message
use $H/forwait.use $H/ctl.cmd >$T/for.out
if grep -q 'await is not allowed inside a for loop; use a while loop' $T/for.out; then ok for-await-refused; else no for-await-refused; fi

if [ $bad = 0 ]; then echo "ALL PASS"; else echo "SOME FAIL"; fi
exit $bad
