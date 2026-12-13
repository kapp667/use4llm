#!/bin/bash
# Hidden end-to-end checks of U9c (refines atomic). Usage: run.sh <worktree>
# Builds USE from the worktree (offline, tests skipped), runs five cases through the real shell.
WT="${1:?usage: run.sh <worktree>}"
source $SCRATCH/s3env.sh
HOME_USE="${USE_RELEASE:?USE_RELEASE not set}"
T="$(mktemp -d)"
trap 'rm -rf "$T"' EXIT
(cd "$WT" && bazel build //use-assembly:use_home >"$T/build.log" 2>&1) || { echo "BUILD FAILED"; tail -20 "$T/build.log"; echo "SOME FAIL"; exit 1; }
JAR="$WT/bazel-bin/use-assembly/use_home/lib/use-gui.jar"
rm -f "$WT/docs/archunit-results/cycles-current-failure-report.txt"

run() { # model cmd -> transcript in $T/<name>.out
  java -jar "$JAR" -H="$HOME_USE" -nogui -nr "$T/$1.use" "$T/$1.cmd" </dev/null >"$T/$1.out" 2>&1
}
FAILED=0
check() { # name, grep-pattern, [-v]
  local name="$1" pat="$2"
  if grep -qF -- "$pat" "$T/$name.out"; then return 0; else echo "  missing in $name: $pat"; return 1; fi
}
absent() {
  if grep -qF -- "$2" "$T/$1.out"; then echo "  unexpected in $1: $2"; return 1; else return 0; fi
}
report() { if [ "$2" = 0 ]; then echo "PASS $1"; else echo "FAIL $1"; FAILED=1; fi; }

# Control: a model without refines. Every step is accepted (passes on the base).
cat >"$T/ctl.use" <<'EOF'
model Ctl
class Cell
attributes
  v : Integer
  done : Boolean
end
class Worker
attributes
  cell : Cell
operations
  process run()
  begin
    label A: self.cell.v := 1;
    label B: self.cell.done := true
  end
end
EOF
cat >"$T/ctl.cmd" <<'EOF'
!create cell : Cell
!cell.v := 0
!cell.done := false
!create w : Worker
!w.cell := cell
step w
step w
?Tuple{v = cell.v, done = cell.done}
EOF
run ctl; rc=0
check ctl "Process w at label B." || rc=1
check ctl "Process w is done." || rc=1
check ctl "Tuple{v=1,done=true}" || rc=1
absent ctl "does not refine" || rc=1
report control-no-refines $rc

# Case 1: identity map, step A is not what the atomic body does. Refused and undone.
sed 's/^end$/end/' "$T/ctl.use" >"$T/c1.use"
printf '\nrefines atomic\n' >>"$T/c1.use"
sed 's/^?.*$//' "$T/ctl.cmd" >"$T/c1.cmd"
cat >>"$T/c1.cmd" <<'EOF'
?Tuple{v = cell.v, done = cell.done}
step
EOF
run c1; rc=0
check c1 "Error: Step of w does not refine atomic: the mapped value of cell.v goes from 0 to 1, and no process body run atomically from the mapped state before the step gives the mapped state after it. The step of w is undone." || rc=1
check c1 "Tuple{v=0,done=false}" || rc=1
check c1 "Process w at label A." || rc=1
report identity-map-refuses-partial-step $rc

# Case 2: map done = true. Both steps are accepted (A matches Run, B is a stutter).
sed 's/^end$/end/' "$T/ctl.use" >"$T/c2.use"
printf '\nrefines atomic\n  map Cell::done = true\n' >>"$T/c2.use"
cp "$T/ctl.cmd" "$T/c2.cmd"
run c2; rc=0
check c2 "Process w at label B." || rc=1
check c2 "Process w is done." || rc=1
check c2 "Tuple{v=1,done=true}" || rc=1
absent c2 "does not refine" || rc=1
report map-constant-accepts-both-steps $rc

# Case 3: a process local is a hidden variable. A step that only sets a local is a stutter.
cat >"$T/c3.use" <<'EOF'
model Hidden
class Cell
attributes
  n : Integer
end
class Worker
attributes
  cell : Cell
operations
  process run()
  begin
    declare t : Integer;
    label A: t := 7;
    label B: self.cell.n := t
  end
end

refines atomic
EOF
cat >"$T/c3.cmd" <<'EOF'
!create cell : Cell
!cell.n := 0
!create w : Worker
!w.cell := cell
step w
?cell.n
step w
?cell.n
EOF
run c3; rc=0
check c3 "Process w at label B." || rc=1
check c3 "-> 0 : Integer" || rc=1
check c3 "-> 7 : Integer" || rc=1
absent c3 "does not refine" || rc=1
report local-step-is-stutter $rc

# Case 4: a refused step is undone, so the same schedule later still holds; replay by write is clean.
cp "$T/c1.use" "$T/c4.use"
cat >"$T/c4.cmd" <<'EOF'
!create cell : Cell
!cell.v := 0
!cell.done := false
!create w : Worker
!w.cell := cell
step w
step w
write
EOF
run c4; rc=0
check c4 "!new Worker('w')" || rc=1
# the echo of the two commands is "c4.cmd> step w"; the write output has bare "step w" lines only if a step was recorded
if grep -qx "step w" "$T/c4.out"; then echo "  write printed a refused step"; rc=1; fi
check c4 "The step of w is undone." || rc=1
report refused-step-not-in-write $rc

if [ "$FAILED" = 0 ]; then echo "ALL PASS"; else echo "SOME FAIL"; fi
