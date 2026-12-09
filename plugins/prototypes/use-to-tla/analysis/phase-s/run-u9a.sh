#!/usr/bin/env bash
# Phase S, unit U9a: a USE process class becomes a PlusCal-faithful multiprocess spec, with no
# settings line. The instances of the class in the initial state are the fixed ProcSet, pc and
# each declared local are functions of the process, each label is one action on self, and
# Next is \E self \in ProcSet. fair process gives WF_vars per process. On five toys, the race of
# u9a/race.use, the same with a lock taken by await (u9a/locked.use), a fair process with a
# labelled while (u9a/loop.use), an await that heads its own step after an assignment
# (u9a/await.use) and a labelled while followed by an unlabelled statement and a goto back
# (u9a/goto.use), USE, the generated spec and the PlusCal judges u9a/Race.tla, u9a/Locked.tla,
# u9a/Loop.tla, u9a/Await.tla and u9a/Goto.tla reach the same states. USE runs every sequence of step commands
# up to a length that covers every judge state, one batch per toy. The generated spec and the
# judge are compared on the counter, pc and the local of each process; USE, which does not show
# a process's locals, on the counter and pc. The race reaches the lost update in all three and the
# lock never does. The loop toy satisfies <>(all done) with fair process and violates it without,
# as the judge does. The spec has PlusCal's Terminating: with checkDeadlock, TLC reports no
# deadlock when every process is done, and still reports one when a process waits forever at an
# await. Refused with a message: a step that can create a process after Init, directly, through a
# call, or by calling the init operation; an await of a process that a statement of its step
# precedes; and a process class without an init operation. Five mutant translators, patched in
# copies of the source in the out dir, fail: locals shared between processes, a label that does
# not end a step, fairness dropped, a step's calls not followed, and the late await not refused.
# Usage: analysis/phase-s/run-u9a.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
tla="$TLA2TOOLS"; fork="$USE_FORK"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }
proj() { python3 -I "$here/u9a/project.py" "$@"; }

echo "== 1. build: the fork's USE home, the translator and the mutants"
if [ ! -f "$fork/use-core/target/use-core-7.5.0.jar" ] || [ ! -f "$fork/use-gui/target/use-gui.jar" ]; then
  (cd "$fork" && { mvn -q -B -o -pl use-core,use-gui -am package -DskipTests || mvn -q -B -pl use-core,use-gui -am package -DskipTests; } >"$out/mvn.txt" 2>&1)
fi
use="$out/use"; cp -r "$USE_RELEASE" "$use"
cp "$fork/use-core/target/use-core-7.5.0.jar" "$use/lib/"; cp "$fork/use-gui/target/use-gui.jar" "$use/lib/use-gui.jar"
rm -f "$use/lib/plugins"/ModelValidatorPlugin*.jar "$use/lib/plugins"/use2tla*.jar
"$tr/build.sh" "$use" >"$out/build.txt" 2>&1 || { tail "$out/build.txt"; fail "the translator does not build"; }
cp "$tr/build/use2tla.jar" "$use/lib/plugins/"
patch() { # <dir> <file> <old> <new>: old replaced by new, once, in a source file of the copy in dir
  python3 -I -c 'import sys
p, old, new = sys.argv[1:4]; s = open(p).read()
if s.count(old) != 1: sys.exit("the mutant does not apply: " + old)
open(p, "w").write(s.replace(old, new))' "$1/plugin/src/org/tzi/use/plugin/tla/$2" "$3" "$4"
}
mutant() { # <name> then (file old new) triples: a copy of the translator so patched, built into $out/<name>-use
  local n="$1"; shift
  mkdir "$out/$n-tr"; cp -r "$tr/plugin" "$tr/build.sh" "$out/$n-tr/"
  while [ $# -gt 0 ]; do patch "$out/$n-tr" "$1" "$2" "$3"; shift 3; done
  cp -r "$out/use" "$out/$n-use"; rm -f "$out/$n-use/lib/plugins"/use2tla*.jar
  "$out/$n-tr/build.sh" "$out/$n-use" >"$out/$n-build.txt" 2>&1 || { tail "$out/$n-build.txt"; fail "the mutant $n does not build"; }
  cp "$out/$n-tr/build/use2tla.jar" "$out/$n-use/lib/plugins/"
}
# Shared locals: every process reads and writes the local t of the first process.
mutant shared Translator.java '+ quote(at.owner().name() + "::" + at.name()) + "][" + o + "])";' \
  '+ quote(at.owner().name() + "::" + at.name()) + "][" + (at.name().equals("t") ? "O_Inc1" : o) + "])";' \
  Ops.java '" EXCEPT !.s.att[" + q(key) + "][" + o + "] = " + v + "]";' \
  '" EXCEPT !.s.att[" + q(key) + "][" + (key.equals("Inc::t") ? "O_Inc1" : o) + "] = " + v + "]";'
# A label that does not end a step: the step that reaches Write runs on through it.
mutant nolabel Split.java 'else if (x instanceof Jump j && invented.contains(j.label())) {' \
  'else if (x instanceof Jump j && (invented.contains(j.label()) || j.label().equals("Write"))) {'
# Fairness dropped: fair process gives no WF.
mutant unfair Ops.java 'return op.processFairness().equals("none") ? "" : op.processFairness();' 'return "";'
# A step's calls not followed: only a new written in the step's own body is seen.
mutant direct Split.java 'if (call instanceof MObjectOperationCallStatement cs' 'if (false && call instanceof MObjectOperationCallStatement cs'
# The late await not refused: a step keeps what it ran before a false await.
mutant lateawait Split.java 'if (proc && stmts.stream().anyMatch(Split::lateAwait))' 'if (false && stmts.stream().anyMatch(Split::lateAwait))'

usecmd() { # <model> <cmd file> <USE home>
  timeout 900 java -Djava.awt.headless=true -jar "${3:-$use}/lib/use-gui.jar" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlc() { # <dir> <module> <cfg> <log>: TLC with the state graph dumped to <dir>/graph.dump
  (cd "$1" && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -dump graph -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}
gen() { # <dir> <model> <out name> [USE home]: tlaops and TLC
  printf 'tlaops model %s\nexit\n' "$1/$3" >"$1/$3.cmd"
  (cd "$1" && usecmd "$2" "$3.cmd" "${4:-}") | grep 'tlaops:' | sed "s|$out/||g" >"$1/$3-msg.txt" || true
  [ -f "$1/$3/UseOps.tla" ] && tlc "$1/$3" UseOps UseOps.cfg tlc.txt || true
}
judge() { # <dir> <module> [cfg lines]: the PlusCal judge translated and run
  mkdir -p "$1"; cp "$here/u9a/$2.tla" "$1/"; { cat "$here/u9a/Judge.cfg"; printf '%s' "${3:-}"; } >"$1/$2.cfg"
  (cd "$1" && java -cp "$tla" pcal.trans -nocfg "$2.tla" >pcal.txt 2>&1) || { cat "$1/pcal.txt"; fail "$2: pcal.trans"; }
  tlc "$1" "$2" "$2.cfg" tlc.txt
}
# One toy: <case> <judge module>. The generated spec, the judge and USE's batch, every state compared.
toy() {
  local d="$out/w/$1" j="$out/w/$1/judge"; mkdir -p "$d"
  cp "$here/u9a/$1.use" "$d/"; gen "$d" "$1.use" gen
  grep -q ' 0 refused' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "$1: the toy has refused rows"; }
  grep -q 'No error has been found' "$d/gen/tlc.txt" || { tail -20 "$d/gen/tlc.txt"; fail "$1: TLC on the generated spec"; }
  grep -q '^ProcSet_Inc == {o \\in InitState.objs : InitState.cls\[o\] \\in {"Inc"}}$' "$d/gen/UseOps.tla" || fail "$1: no ProcSet of the instances at Init"
  grep -qE '^  \\/ \\E self \\in ProcSet_Inc : Step_call_Inc_run_' "$d/gen/UseOps.tla" || fail "$1: Next does not range over ProcSet"
  judge "$j" "$2"
  grep -q 'No error has been found' "$j/tlc.txt" || { tail -20 "$j/tlc.txt"; fail "$2: TLC on the judge"; }
  local n; n="$(proj cmds "$1" "$d/schedules.cmd")"
  (cd "$d" && usecmd "$1.use" schedules.cmd) >"$d/use.txt"
  jv="$(proj tlc "$1" "$j/graph.dump")"; gv="$(proj tlc "$1" "$d/gen/graph.dump")"
  jn="$(proj tlc "$1" "$j/graph.dump" nolocal)"; uv="$(proj use "$1" "$d/use.txt")"
  [ -n "$jv" ] || fail "$1: no judge state read"
  [ "$gv" = "$jv" ] || fail "$1: the generated spec reaches {$gv}, the judge {$jv}"
  [ "$uv" = "$jn" ] || fail "$1: USE reaches {$uv}, the judge {$jn}"
  echo "  $1: $(head -1 "$d/gen-msg.txt")"
  echo "  $1: $n step sequences in one USE run, $(grep -c '^Process .* blocked at await' "$d/use.txt" || true) blocked steps"
  echo "  $1: the generated spec and the judge reach the same $(echo "$jv" | wc -w) states with pc and the local per process; USE reaches the same $(echo "$uv" | wc -w) on the counter and pc"
}

echo "== 2. the race: two processes, Read then Write"
toy race Race
echo " $jv " | grep -q ' 1,Done,Done,0,0 ' || fail "race: the judge does not reach the lost update"
echo " $uv " | grep -q ' 1,Done,Done ' || fail "race: USE does not reach the lost update"
racev="$jv"
echo "  race: the lost update n = 1 with both done is reached by USE, the generated spec and the judge"

echo "== 3. the lock taken by await: never both done with n = 1"
toy locked Locked
echo " $jv " | grep -q ',Done,Done,' || fail "locked: no state with both done"
echo " $jv " | grep -q ' 1,[a-z]*,Done,Done' && fail "locked: the lost update is reached"
grep -q 'blocked at await' "$out/w/locked/use.txt" || fail "locked: no USE step blocks at the await"
grep -q 'is still blocked' "$out/w/locked/use.txt" || fail "locked: USE never refuses a blocked step"
echo "  locked: every state with both done has n = 2, in USE, the generated spec and the judge"

echo "== 4. the loop: <>(all done) holds with fair process and fails without it, as on the judge"
toy loop Loop
loopprop() { # <gen dir> <log>: AllDone on the generated module
  printf -- '---- MODULE Probe ----\nEXTENDS UseOps\nAllDone == <>(\\A p \\in ProcSet_Inc : st.att["Inc::pc"][p] = "done")\n====\n' >"$1/Probe.tla"
  { grep -vE '^(SPECIFICATION|INIT|NEXT|PROPERTY) ' "$1/UseOps.cfg"; echo "SPECIFICATION Spec"; echo "PROPERTY AllDone"; } >"$1/probe.cfg"
  (cd "$1" && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$2" -config probe.cfg Probe </dev/null >"$2" 2>&1 || true)
}
d="$out/w/loop"
grep -q '^  /\\ \\A self \\in ProcSet_Inc : WF_vars(Step_call_Inc_run_Start(self) \\/ Step_call_Inc_run_Turn(self))$' "$d/gen/UseOps.tla" || fail "loop: no WF_vars per process"
loopprop "$d/gen" prop.txt
grep -q 'No error has been found' "$d/gen/prop.txt" || { tail -20 "$d/gen/prop.txt"; fail "loop: AllDone fails on the fair generated spec"; }
judge "$d/judge-prop" Loop 'PROPERTY AllDone
'
grep -q 'No error has been found' "$d/judge-prop/tlc.txt" || fail "loop: AllDone fails on the fair judge"
mkdir -p "$d/unfair"; sed 's/^  fair process run()/  process run()/' "$here/u9a/loop.use" >"$d/unfair/loop.use"
cmp -s "$d/unfair/loop.use" "$here/u9a/loop.use" && fail "the unfair loop changed nothing"
gen "$d/unfair" loop.use gen
grep -q 'WF_vars' "$d/unfair/gen/UseOps.tla" && fail "loop without fair: the spec keeps a fairness"
loopprop "$d/unfair/gen" prop.txt
grep -q 'Temporal property AllDone was violated' "$d/unfair/gen/prop.txt" || { tail -20 "$d/unfair/gen/prop.txt"; fail "loop without fair: AllDone is not violated on the generated spec"; }
mkdir -p "$d/judge-unfair"; sed 's/^fair process Inc/process Inc/' "$here/u9a/Loop.tla" >"$d/judge-unfair/LoopUnfair.tla.in"
sed -i 's/^---- MODULE Loop ----/---- MODULE LoopUnfair ----/' "$d/judge-unfair/LoopUnfair.tla.in"; mv "$d/judge-unfair/LoopUnfair.tla.in" "$d/judge-unfair/LoopUnfair.tla"
{ cat "$here/u9a/Judge.cfg"; echo "PROPERTY AllDone"; } >"$d/judge-unfair/LoopUnfair.cfg"
(cd "$d/judge-unfair" && java -cp "$tla" pcal.trans -nocfg LoopUnfair.tla >pcal.txt 2>&1 && tlc . LoopUnfair LoopUnfair.cfg tlc.txt) || fail "LoopUnfair: pcal.trans"
grep -q 'Temporal property AllDone was violated' "$d/judge-unfair/tlc.txt" || fail "loop without fair: AllDone is not violated on the judge"
echo "  loop: AllDone holds on the fair generated spec and the fair judge, and is violated on both without fair"

echo "== 5. an await that heads its own step, and a goto back over a labelled while"
toy await Await
grep -q 'blocked at await' "$out/w/await/use.txt" || fail "await: no USE step blocks at the await"
echo " $jv " | grep -q ' 1,false,W ' || fail "await: the judge does not wait at W with n = 1"
echo " $uv " | grep -q ' 1,false,W ' || fail "await: USE does not wait at W with n = 1"
echo "  await: n = 1 kept while the process waits at W, in USE, the generated spec and the judge"
toy goto Goto
echo " $jv " | grep -q ' 5,Start,1 ' || fail "goto: the judge does not jump back to Start"
echo " $jv " | grep -q ' 110,Done,1 ' || fail "goto: the judge does not end at n = 110"
echo " $uv " | grep -q ' 5,Start ' && echo " $uv " | grep -q ' 110,Done ' || fail "goto: USE does not jump back to Start or end at n = 110"
echo "  goto: the jump back to Start with k = 1 and the end at n = 110 are reached by USE, the generated spec and the judge"

echo "== 6. checkDeadlock: no deadlock when every process is done, one when a process waits forever"
d="$out/w/deadlock"; mkdir -p "$d"
sed 's/invariants="every-state")$/invariants="every-state", checkDeadlock="true")/' "$here/u9a/race.use" >"$d/done.use"
cmp -s "$d/done.use" "$here/u9a/race.use" && fail "the race with checkDeadlock changed nothing"
gen "$d" done.use gen
grep -q '^CHECK_DEADLOCK TRUE' "$d/gen/UseOps.cfg" || fail "done: the cfg does not check deadlock"
grep -q '^  \\/ Terminating$' "$d/gen/UseOps.tla" || fail "done: Next has no Terminating"
grep -q 'No error has been found' "$d/gen/tlc.txt" || { tail -20 "$d/gen/tlc.txt"; fail "done: TLC reports an error when every process is done"; }
sed 's/invariants="every-state")$/invariants="every-state", checkDeadlock="true")/' "$here/u9a/await.use" >"$d/blocked.use"
cmp -s "$d/blocked.use" "$here/u9a/await.use" && fail "the await toy with checkDeadlock changed nothing"
gen "$d" blocked.use gen2
grep -q 'Deadlock reached' "$d/gen2/tlc.txt" || { tail -20 "$d/gen2/tlc.txt"; fail "blocked: TLC reports no deadlock for a process that waits forever"; }
echo "  the race with checkDeadlock: no error; the await toy, whose process waits at W forever: Deadlock reached"

echo "== 7. refused with a message: a step that can create a process, a late await, a process class with no init"
d="$out/w/refuse"; mkdir -p "$d"
sed 's/^  n : Integer$/  n : Integer\noperations\n  @tla(step="call")\n  spawn()\n  begin\n    declare q : Inc;\n    q := new Inc\n  end/' "$here/u9a/race.use" >"$d/spawn.use"
gen "$d" spawn.use gen
grep -q 'split refused Counter::spawn: it runs in a step and can create an instance of the process class Inc, directly or through a call, and a PlusCal process set is fixed at Init' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "spawn: no refusal message"; }
[ ! -f "$d/gen/UseOps.tla" ] || fail "spawn: a spec was written"
echo "  spawn: $(head -1 "$d/gen-msg.txt")"
sed '0,/^end$/s//  @tla(step="call")\n  more()\n  begin\n    self.setup()\n  end\nend/' "$here/u9a/race.use" >"$d/calls-init.use"
grep -q '^    self.setup()$' "$d/calls-init.use" || fail "calls-init: the step was not added"
gen "$d" calls-init.use gen3
grep -q 'split refused World::more: it runs in a step and can create an instance of the process class Inc, directly or through a call' "$d/gen3-msg.txt" || { cat "$d/gen3-msg.txt"; fail "calls-init: no refusal message"; }
[ ! -f "$d/gen3/UseOps.tla" ] || fail "calls-init: a spec was written"
echo "  calls-init: $(head -1 "$d/gen3-msg.txt")"
sed 's/^    label W: await /    await /' "$here/u9a/await.use" >"$d/late-await.use"
cmp -s "$d/late-await.use" "$here/u9a/await.use" && fail "late-await: the label was not removed"
gen "$d" late-await.use gen4
grep -q 'split refused Inc::run: an await of a process must be the first statement of its step: put a label right before the await' "$d/gen4-msg.txt" || { cat "$d/gen4-msg.txt"; fail "late-await: no refusal message"; }
[ ! -f "$d/gen4/UseOps.tla" ] || fail "late-await: a spec was written"
echo "  late-await: $(head -1 "$d/gen4-msg.txt")"
sed 's/^@tla(init="World::setup", /@tla(/' "$here/u9a/race.use" >"$d/noinit.use"
gen "$d" noinit.use gen2
grep -q 'split refused Inc::run: a process set is the instances of Inc in the initial state; give the model an init operation' "$d/gen2-msg.txt" || { cat "$d/gen2-msg.txt"; fail "noinit: no refusal message"; }
echo "  noinit: $(head -1 "$d/gen2-msg.txt")"

echo "== 8. the broken variants"
d="$out/w/race"; gen "$d" race.use gen-shared "$out/shared-use"
mv="$(proj tlc race "$d/gen-shared/graph.dump")"
[ -n "$mv" ] && [ "$mv" != "$racev" ] || fail "the shared-locals mutant reaches the judge's states: {$mv}"
echo "  shared locals: the generated spec reaches {$mv}; judge {$racev}. The comparison fails"
gen "$d" race.use gen-nolabel "$out/nolabel-use"
mv="$(proj tlc race "$d/gen-nolabel/graph.dump")"
[ -n "$mv" ] && [ "$mv" != "$racev" ] || fail "the label mutant reaches the judge's states: {$mv}"
echo " $mv " | grep -q ' 1,Done,Done' && fail "the label mutant still reaches the lost update"
echo "  label that does not end a step: {$mv}, no lost update; judge {$racev}. The comparison fails"
d="$out/w/loop"; gen "$d" loop.use gen-unfair "$out/unfair-use"
loopprop "$d/gen-unfair" prop.txt
grep -q 'Temporal property AllDone was violated' "$d/gen-unfair/prop.txt" || { tail -20 "$d/gen-unfair/prop.txt"; fail "the fairness mutant satisfies AllDone"; }
echo "  fairness dropped: AllDone is violated on the fair loop toy, as the fair judge never is. Caught"
d="$out/w/refuse"; gen "$d" calls-init.use gen-direct "$out/direct-use"
grep -q 'split refused World::more' "$d/gen-direct-msg.txt" && fail "the calls mutant still refuses the step that calls init"
[ -f "$d/gen-direct/UseOps.tla" ] || fail "the calls mutant writes no spec"
echo "  calls not followed: the step World::more, which calls the init operation, translates with no refusal. The case fails"
gen "$d" late-await.use gen-late "$out/lateawait-use"
grep -q 'an await of a process must be the first statement of its step' "$d/gen-late-msg.txt" && fail "the late-await mutant still refuses"
[ -f "$d/gen-late/UseOps.tla" ] || fail "the late-await mutant writes no spec"
echo "  late await not refused: the body with an await after an assignment in the same step translates. The case fails"
echo "U9a OK"
