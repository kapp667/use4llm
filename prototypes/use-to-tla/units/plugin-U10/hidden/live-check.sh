#!/bin/bash
# live-check.sh <checkout> <tlc_jar>
# The Live line of U10: on refuse-enabled-body.use, `tla out` prints four error lines, one for the step that holds
# oclIsEnabled() and one for each of the 3 invariants that read ENABLED of its process, writes no file, and exits 2.
# On u7-lock.use, `tla -check` generates and runs TLC, and the run is no refusal of oclIsEnabled().
# Builds //use-assembly:use_home in the checkout, in the Bazel output base $OB when it is set. Prints PASS or FAIL lines, and exits 0 only when every line is PASS.
set -u
C=$(cd "$1" && pwd); TLC=$2
WORK=$(mktemp -d); trap 'rm -rf "$WORK"' EXIT
(cd "$C" && PATH=/usr/local/bin:/usr/bin:/bin:/opt/node22/bin BAZEL_DO_NOT_DETECT_CPP_TOOLCHAIN=1 bazel ${OB:+--output_base=$OB} build --symlink_prefix=/ //use-assembly:use_home >"$WORK/build.log" 2>&1) \
	|| { echo "FAIL build"; tail -20 "$WORK/build.log"; exit 1; }
H=$(cd "$C" && PATH=/usr/local/bin:/usr/bin:/bin:/opt/node22/bin BAZEL_DO_NOT_DETECT_CPP_TOOLCHAIN=1 bazel ${OB:+--output_base=$OB} info bazel-bin 2>/dev/null)/use-assembly/use_home
M=$C/p2p/tla-plugin/handover/models/b
fail=0
check() { if [ "$1" = "$2" ]; then echo "PASS $3"; else echo "FAIL $3: expected [$2], got [$1]"; fail=1; fi; }

# The lines, read without -q, which prints no error line.
mkdir -p "$WORK/r"; cd "$WORK/r" || exit 1
echo "tla out" > script.cmd
java -jar "$H/lib/use-gui.jar" -H="$H" -nogui -nr "$M/refuse-enabled-body.use" script.cmd </dev/null >transcript.txt 2>&1
grep '^Error: ' transcript.txt > errors.txt
check "$(cat errors.txt)" "Error: tla: ENABLED_OUTSIDE_INVARIANT W::run: oclIsEnabled() is accepted in an invariant only, under and, or, not, implies, and exists or forAll over allInstances()
Error: tla: ENABLED_OF_REFUSED_STEP Lock::SomeoneCanMove: the invariant reads oclIsEnabled() of W::run, whose process is refused
Error: tla: ENABLED_OF_REFUSED_STEP Lock::EnP1: the invariant reads oclIsEnabled() of W::run, whose process is refused
Error: tla: ENABLED_OF_REFUSED_STEP Lock::EnP2: the invariant reads oclIsEnabled() of W::run, whose process is refused" "four error lines on refuse-enabled-body.use"
check "$(ls out 2>/dev/null | wc -l)" "0" "no file written for refuse-enabled-body.use"
# The exit code, read with -q.
rm -rf out
java -jar "$H/lib/use-gui.jar" -H="$H" -nogui -nr -q "$M/refuse-enabled-body.use" script.cmd </dev/null >/dev/null 2>&1
check "$?" "2" "exit code of refuse-enabled-body.use"

# The nearby case: the same lock with oclIsEnabled() in invariants only generates, and TLC runs on it.
mkdir -p "$WORK/l"; cd "$WORK/l" || exit 1
echo "tla -check -tlc $TLC out" > script.cmd
java -jar "$H/lib/use-gui.jar" -H="$H" -nogui -nr "$M/u7-lock.use" script.cmd </dev/null >transcript.txt 2>&1
check "$(grep -c 'ENABLED_OUTSIDE_INVARIANT\|ENABLED_OF_REFUSED_STEP\|UNKNOWN_OPERATION\|UNKNOWN_EXPRESSION' transcript.txt)" "0" "u7-lock.use is not refused"
check "$(grep -c '(ENABLED W_run(it__w))' out/Lock.tla 2>/dev/null)" "3" "u7-lock.use invariants read ENABLED W_run"
exit $fail
# Public journey: .claude/skills/verify-tla-plugin/journeys/enabled-refused
