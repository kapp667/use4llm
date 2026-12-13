#!/bin/bash
# run.sh <worktree>: builds USE from the worktree (offline, no tests) and runs end-to-end cases.
# Uses stdout and stderr of the jar as one ordered stream and drops the JAVA_TOOL_OPTIONS line.
W=$(cd "$1" && pwd); H=$(cd "$(dirname "$0")" && pwd)
C=$H/../claims
source $SCRATCH/s3env.sh
LOCK=$SCRATCH/fork.lock
(cd "$W" && forklock bazel build //use-assembly:use_home >/tmp/hidden-build.log 2>&1) || { echo "BUILD FAILED"; tail -5 /tmp/hidden-build.log; echo "SOME FAIL"; exit 1; }
J=$W/bazel-bin/use-assembly/use_home/lib/use-gui.jar
T=$(mktemp -d)
# usegui <model> <cmdfile>: prints the ordered output of the run.
usegui() { forklock java -jar "$J" -H="$USE_RELEASE" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v 'Picked up'; }
# withsetup <cmds...>: the lock setup of claims/setup.inc, then the given lines.
mk() { cat "$C/setup.inc"; printf '%s\n' "$@"; }
FAILS=0
ok() { if [ "$2" = ok ]; then echo "PASS $1"; else echo "FAIL $1 ($2)"; FAILS=1; fi; }
has() { grep -qF -- "$2" <<<"$1"; }

# control: identifiers named like the new operation keep working (passes today).
printf '%s\n' '!create a : Lamp' '!a.enable()' '?a.enabled' '?Lamp.allInstances()->select(enabled)' >$T/c0
o=$(usegui $C/ident.use $T/c0)
if has "$o" '-> true : Boolean' && has "$o" '-> Set{a} : Set(Lamp)'; then ok control-identifiers ok; else ok control-identifiers "got: $o"; fi

# mid: only the middle element of the range runs (await v = 7); the choice number is read from USE's own list.
mk 'step p1' 'step p1 1' >$T/m1
o=$(usegui $C/lock7.use $T/m1)
N=$(grep -o '[0-9]* for 7' <<<"$o" | head -1 | cut -d' ' -f1)
mk 'step p1' '?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled()}' "step p1 1 $N" '?l.n' '?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled()}' >$T/m2
o=$(usegui $C/lock7.use $T/m2)
if [ -n "$N" ] && has "$o" '-> Tuple{p1=true,p2=false} : Tuple(p1:Boolean,p2:Boolean)' && has "$o" '-> 7 : Integer'; then ok mid-element ok; else ok mid-element "N=$N got: $o"; fi

# shuffled range: Set{9, 5, 7} is not iterated in its printed order; only 9 runs; the number comes from the printed list.
cat >$T/shuf.use <<'EOF'
model Shuf
class C
attributes
  n : Integer
operations
  process run()
  begin
    label A: with v in Set{9, 5, 7} do await v = 9; self.n := v end;
    label B: self.n := self.n + 1
  end
end
class E
attributes
  n : Integer
operations
  process run()
  begin
    label A: with v in Set{1, 2}->select(x | x > 5) do self.n := v end
  end
end
EOF
printf '%s\n' '!create c : C' '!c.n := 0' '?c.oclIsEnabled()' 'step c' >$T/s1
o=$(usegui $T/shuf.use $T/s1)
N=$(grep -o '[0-9]* for 9' <<<"$o" | head -1 | cut -d' ' -f1)
printf '%s\n' '!create c : C' '!c.n := 0' '?c.oclIsEnabled()' 'step' "step c $N" '?c.n' '?c.oclIsEnabled()' 'step c' '?c.oclIsEnabled()' '?c.n' 'step' >$T/s2
o=$(usegui $T/shuf.use $T/s2)
if [ -n "$N" ] && [ "$(grep -c -- '-> true : Boolean' <<<"$o")" = 2 ] && has "$o" '-> false : Boolean' && has "$o" '-> 10 : Integer' && has "$o" 'Process c at label A.' && has "$o" 'Process c is done.' && has "$o" '-> 9 : Integer'; then ok shuffled-range ok; else ok shuffled-range "N=$N got: $o"; fi

# empty range: the step is disabled, so false, not an error; the object does not move.
printf '%s\n' '!create e : E' '?e.oclIsEnabled()' 'step' >$T/e1
o=$(usegui $T/shuf.use $T/e1)
if has "$o" '-> false : Boolean' && has "$o" 'Process e at label A.' && ! has "$o" 'Could not evaluate'; then ok empty-range-false ok; else ok empty-range-false "got: $o"; fi

# failure that is not a disabled step is an error, never false.
mk '!create s : Spy' '!s.w := p1' '?Tuple{p1 = p1.oclIsEnabled(), s = s.oclIsEnabled()}' '?s.oclIsEnabled()' >$T/y1
o=$(usegui $C/misc.use $T/y1)
if has "$o" 'Could not evaluate' && ! has "$o" 's=false' && ! has "$o" '-> false : Boolean'; then ok error-not-false ok; else ok error-not-false "got: $o"; fi

# blocked process: after step p2 blocks at the lock, it stays disabled until p1 releases it.
mk 'step p1' 'step p2' '?p2.oclIsEnabled()' 'step p1 1 3' 'step p1' '?p2.oclIsEnabled()' >$T/b1
o=$(usegui $C/lock.use $T/b1)
if [ "$(grep -c -- '-> false : Boolean' <<<"$o")" = 1 ] && [ "$(grep -c -- '-> true : Boolean' <<<"$o")" = 1 ] && has "$o" 'blocked at await self.l.free'; then ok blocked-then-free ok; else ok blocked-then-free "got: $o"; fi

rm -rf "$T"
if [ $FAILS = 0 ]; then echo "ALL PASS"; else echo "SOME FAIL"; fi
