#!/usr/bin/env bash
# Phase S, unit U7: USE's p.oclIsEnabled(), in an invariant, as TLA+'s ENABLED of the step action
# of process p, the disjunction of its label steps with p in place of self. On the toy
# u7/lock.use, the PlusCal probe u7/Lock.tla as a USE process class, two workers take a lock; in
# Crit an either branch runs only for n = 0 and, through a with whose await lets only 9 through, for
# one element of the range. The invariants EnP1 and EnP2 hold oclIsEnabled() of each worker. In every
# reachable state, USE's oclIsEnabled(), the generated spec's ENABLED (the value of EnP1 and EnP2,
# printed per state by a ShowEnabled invariant over the generated module) and the judge's ENABLED W(p)
# give the 9 rows of the table of the unit's spec. SomeoneCanMove fails in USE and in TLC, as both
# reach the states where no worker can move. Two mutant translators, patched in copies of the source
# in the out dir, change the table: TRUE in place of ENABLED, and ENABLED of the first label step only.
# Section 8 (U7b): in u7/fail.use, step Rel fails (other is undefined) and USE undoes it, so oclIsEnabled() is false
# there. The generated spec writes the step as Fail, so ENABLED is false. In the 5 reachable states USE, the generated
# spec and the judge LockFail.tla agree on oclIsEnabled() and ENABLED and on the verdict of each invariant. No translator change.
# Usage: analysis/phase-s/run-u7.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
tla="$TLA2TOOLS"; fork="$USE_FORK"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }
proj() { python3 -I "$here/u7/project.py" "$@"; }

echo "== 1. build: the fork's USE home, the translator and the mutants"
if [ ! -f "$fork/use-core/target/use-core-7.5.0.jar" ] || [ ! -f "$fork/use-gui/target/use-gui.jar" ]; then
  (cd "$fork" && { mvn -q -B -o -pl use-core,use-gui -am package -DskipTests || mvn -q -B -pl use-core,use-gui -am package -DskipTests; } >"$out/mvn.txt" 2>&1)
fi
use="$out/use"; cp -r "$USE_RELEASE" "$use"
cp "$fork/use-core/target/use-core-7.5.0.jar" "$use/lib/"; cp "$fork/use-gui/target/use-gui.jar" "$use/lib/use-gui.jar"
rm -f "$use/lib/plugins"/ModelValidatorPlugin*.jar "$use/lib/plugins"/use2tla*.jar
"$tr/build.sh" "$use" >"$out/build.txt" 2>&1 || { tail "$out/build.txt"; fail "the translator does not build"; }
cp "$tr/build/use2tla.jar" "$use/lib/plugins/"
mutant() { # <name> <old> <new> [<old> <new>]: a translator with each old text replaced once, in $out/<name>-use
  mkdir "$out/$1-tr"; cp -r "$tr/plugin" "$tr/build.sh" "$out/$1-tr/"
  python3 -I -c 'import sys
p, pairs = sys.argv[1], sys.argv[2:]; s = open(p).read()
for old, new in zip(pairs[::2], pairs[1::2]):
    if s.count(old) != 1: sys.exit("the mutant does not apply: " + old)
    s = s.replace(old, new)
open(p, "w").write(s)' "$out/$1-tr/plugin/src/org/tzi/use/plugin/tla/Translator.java" "${@:2}"
  cp -r "$use" "$out/$1-use"; rm -f "$out/$1-use/lib/plugins"/use2tla*.jar
  "$out/$1-tr/build.sh" "$out/$1-use" >"$out/$1-build.txt" 2>&1 || { tail "$out/$1-build.txt"; fail "the mutant $1 does not build"; }
  cp "$out/$1-tr/build/use2tla.jar" "$out/$1-use/lib/plugins/"
}
# TLA+ TRUE in place of ENABLED: every process counts as enabled.
mutant true '"ENABLED (" + String.join(" \\/ ", steps).replace("(self)", "(" + n[0] + ")") + ")"' '"TRUE"'
# ENABLED of the first label step only: a process at a later label counts as disabled.
mutant first 'String.join(" \\/ ", steps).replace(' 'steps.get(0).replace('

usecmd() { # <model> <cmd file> [USE home]
  timeout 900 java -Djava.awt.headless=true -jar "${3:-$use}/lib/use-gui.jar" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlc() { # <dir> <module> <cfg> <log>: TLC with the state graph dumped to <dir>/graph.dump
  (cd "$1" && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -dump graph -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}
gen() { # <dir> <model> <out name> [USE home]: tlaops, then TLC on the spec
  printf 'tlaops model %s\nexit\n' "$1/$3" >"$1/$3.cmd"
  (cd "$1" && usecmd "$2" "$3.cmd" "${4:-}") | grep 'tlaops:' | sed "s|$out/||g" >"$1/$3-msg.txt" || true
  [ -f "$1/$3/UseOps.tla" ] && tlc "$1/$3" UseOps UseOps.cfg tlc.txt || true
}


echo "== 2. the generated spec: no refusal, ENABLED of the label steps of W"
d="$out/w"; mkdir -p "$d"; cp "$here/u7/lock.use" "$here/u7/states.cmd" "$d/"
gen "$d" lock.use gen
grep -q ' 0 refused' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "the toy has refused rows"; }
grep -qE 'ENABLED \(Step_call_W_run_Acq\(a_[0-9]+\) \\/ Step_call_W_run_Crit\(a_[0-9]+\) \\/ Step_call_W_run_Rel\(a_[0-9]+\)\)' "$d/gen/UseOps.tla" || fail "the spec lacks ENABLED of the three label steps"
grep -q 'Invariant Inv_Lock_\w* is violated' "$d/gen/tlc.txt" || { tail -20 "$d/gen/tlc.txt"; fail "TLC on the generated spec finds no violated invariant"; }
echo "  $(head -1 "$d/gen-msg.txt")"

show() { # <spec dir>: TLC with the invariant ShowEnabled, which prints each distinct state and EnP1, EnP2 of the generated module
  cat >"$1/PerState.tla" <<'TLA'
---- MODULE PerState ----
EXTENDS UseOps, TLC
P(i) == CHOOSE o \in ProcSet_W : st.att["W::id"][o] = i
L == CHOOSE o \in st.objs : st.cls[o] = "Lock"
ShowEnabled == PrintT(<<st.att["W::pc"][P("p1")], st.att["W::pc"][P("p2")], st.att["Lock::n"][L], st.att["Lock::free"][L],
  Inv_Lock_EnP1_value(st), Inv_Lock_EnP2_value(st)>>)
====
TLA
  { grep -v '^INVARIANT' "$1/UseOps.cfg"; echo "INVARIANT ShowEnabled"; } >"$1/PerState.cfg"
  tlc "$1" PerState PerState.cfg show.txt
  grep -q 'No error has been found' "$1/show.txt" || { tail -20 "$1/show.txt"; fail "TLC with ShowEnabled on $1"; }
}

echo "== 3. the judge Lock.tla: ENABLED W(p) in its 9 states is the table of the spec"
mkdir -p "$d/judge"; cp "$here/u7/Lock.tla" "$here/u7/Lock.cfg" "$d/judge/"
tlc "$d/judge" Lock Lock.cfg tlc.txt
grep -q 'No error has been found' "$d/judge/tlc.txt" || { tail -20 "$d/judge/tlc.txt"; fail "TLC on the judge"; }
proj table >"$d/table.txt"; proj tlc "$d/judge/tlc.txt" >"$d/judge.txt"
grep -q ' 9 distinct states found' "$d/judge/tlc.txt" || fail "the judge does not reach 9 distinct states"
cmp -s "$d/judge.txt" "$d/table.txt" || { diff "$d/judge.txt" "$d/table.txt"; fail "the judge differs from the table"; }
echo "  the judge: 9 distinct states, ENABLED W(p1) and W(p2) as in the table"

echo "== 4. the generated spec: ENABLED in each reachable state, and the same 9 states"
show "$d/gen"; proj tlc "$d/gen/show.txt" >"$d/gen.txt"
cmp -s "$d/gen.txt" "$d/table.txt" || { diff "$d/gen.txt" "$d/table.txt"; fail "the generated spec differs from the table"; }
gs="$(grep -oE '[0-9]+ distinct states found' "$d/gen/show.txt" | cut -d' ' -f1)"
[ "$(wc -l <"$d/gen.txt")" = 9 ] || fail "the generated spec projects to $(wc -l <"$d/gen.txt") states, not 9"
[ "$gs" = 9 ] || fail "TLC finds $gs distinct states of the generated spec, the judge 9"
echo "  the generated spec: $gs distinct states (st and last), 9 distinct states of the model, ENABLED as in the table"

echo "== 5. USE: oclIsEnabled() in each of the 9 states, and check fails where no worker can move"
(cd "$d" && usecmd lock.use states.cmd) >"$d/use.txt"
proj use "$d/use.txt" >"$d/use-rows.txt"
cmp -s "$d/use-rows.txt" "$d/table.txt" || { diff "$d/use-rows.txt" "$d/table.txt"; fail "USE differs from the table"; }
printf '!create l : Lock\n!l.setup()\ncheck\nstep W1\nstep W1 1 3\nstep W1\nstep W2\ncheck\nexit\n' >"$d/check.cmd"
(cd "$d" && usecmd lock.use check.cmd) >"$d/check.txt"
[ "$(grep -c 'Lock::SomeoneCanMove.: OK' "$d/check.txt")" = 1 ] && [ "$(grep -c 'Lock::SomeoneCanMove.: FAILED' "$d/check.txt")" = 1 ] \
  || { cat "$d/check.txt"; fail "USE's check of SomeoneCanMove"; }
echo "  USE: the same 9 rows; SomeoneCanMove holds at the start and fails in (Done, Crit), as TLC reports it violated"
grep -q 'Invariant Inv_Lock_SomeoneCanMove is violated' "$d/gen/tlc.txt" || { cp "$d/gen/UseOps.cfg" "$d/gen/one.cfg"; sed -i '/^INVARIANT Inv_Lock_En/d' "$d/gen/one.cfg"; tlc "$d/gen" UseOps one.cfg one.txt
  grep -q 'Invariant Inv_Lock_SomeoneCanMove is violated' "$d/gen/one.txt" || { tail -20 "$d/gen/one.txt"; fail "TLC does not report SomeoneCanMove violated"; }; }

echo "== 6. outside an invariant: oclIsEnabled() in a process body is refused, and so is ENABLED of that process"
sed 's/^    label Rel: self.l.free := true$/    label Rel: self.l.free := self.oclIsEnabled()/' "$d/lock.use" >"$d/body.use"
grep -q 'free := self.oclIsEnabled()' "$d/body.use" || fail "the body variant does not apply"
gen "$d" body.use gen-body
grep -qP '^step\t.*run_Rel\trefused\toclIsEnabled\(\) outside an invariant' "$d/gen-body/ops.tsv" || { grep -v translated "$d/gen-body/ops.tsv" || cat "$d/gen-body-msg.txt"; fail "the step with oclIsEnabled() in its body is not refused"; }
[ "$(grep -cP '^invariant\t.*\trefused\toclIsEnabled\(\) of a process without its translated steps' "$d/gen-body/ops.tsv")" = 3 ] || { grep -v translated "$d/gen-body/ops.tsv"; fail "an invariant reads ENABLED of a process with a refused step"; }
echo "  the step W::run_Rel and the 3 invariants are refused with a message"

echo "== 7. the broken variants change the table"
for m in true first; do
  gen "$d" lock.use gen-$m "$out/$m-use"; show "$d/gen-$m"; proj tlc "$d/gen-$m/show.txt" >"$d/gen-$m.txt"
  cmp -s "$d/gen-$m.txt" "$d/table.txt" && fail "the mutant $m gives the table"
  echo "  $m: $(diff "$d/gen-$m.txt" "$d/table.txt" | grep -c '^<') rows differ from the table"
done

echo "== 8. a step that fails: oclIsEnabled() is false in USE, ENABLED is false in TLC, and the verdicts agree"
f="$out/f"; mkdir -p "$f/judge"; cp "$here/u7/fail.use" "$here/u7/fail.cmd" "$f/"
gen "$f" fail.use gen
grep -q ' 0 refused' "$f/gen-msg.txt" || { cat "$f/gen-msg.txt"; fail "the failing variant has refused rows"; }
show4() { # <spec dir>: like show, with the values of all four invariants
  cat >"$1/PerState.tla" <<'TLA'
---- MODULE PerState ----
EXTENDS UseOps, TLC
P(i) == CHOOSE o \in ProcSet_W : st.att["W::id"][o] = i
L == CHOOSE o \in st.objs : st.cls[o] = "Lock"
ShowEnabled == PrintT(<<st.att["W::pc"][P("p1")], st.att["W::pc"][P("p2")], st.att["Lock::n"][L], st.att["Lock::free"][L],
  Inv_Lock_EnP1_value(st), Inv_Lock_EnP2_value(st), Inv_Lock_SomeoneCanMove_value(st), Inv_Lock_NoStuck_value(st)>>)
====
TLA
  { grep -v '^INVARIANT' "$1/UseOps.cfg"; echo "INVARIANT ShowEnabled"; } >"$1/PerState.cfg"
  tlc "$1" PerState PerState.cfg show.txt
  grep -q 'No error has been found' "$1/show.txt" || { tail -20 "$1/show.txt"; fail "TLC with ShowEnabled on $1"; }
}
cp "$here/u7/LockFail.tla" "$f/judge/"; grep -v '^INVARIANT SomeoneCanMove' "$here/u7/LockFail.cfg" >"$f/judge/Show.cfg"
tlc "$f/judge" LockFail Show.cfg show.txt
grep -q ' 5 distinct states found' "$f/judge/show.txt" || { tail -20 "$f/judge/show.txt"; fail "the failing judge does not reach 5 distinct states"; }

cp "$here/u7/LockFail.cfg" "$f/judge/"; tlc "$f/judge" LockFail LockFail.cfg inv.txt
grep -q 'Invariant SomeoneCanMove is violated' "$f/judge/inv.txt" || fail "the failing judge does not violate SomeoneCanMove"
python3 -I "$here/u7/fproj.py" judge "$f/judge/show.txt" >"$f/judge.txt"
show4 "$f/gen"; python3 -I "$here/u7/fproj.py" tlc "$f/gen/show.txt" >"$f/gen.txt"
(cd "$f" && usecmd fail.use fail.cmd) >"$f/use.txt"
python3 -I "$here/u7/fproj.py" use "$f/use.txt" >"$f/use-rows.txt"
[ "$(wc -l <"$f/judge.txt")" = 5 ] || fail "the failing judge projects to $(wc -l <"$f/judge.txt") rows, not 5"
cmp -s "$f/gen.txt" "$f/judge.txt" || { diff "$f/gen.txt" "$f/judge.txt"; fail "the generated spec differs from the failing judge"; }
cmp -s "$f/use-rows.txt" "$f/judge.txt" || { diff "$f/use-rows.txt" "$f/judge.txt"; fail "USE differs from the failing judge"; }
grep -v '^INVARIANT' "$f/gen/UseOps.cfg" >"$f/gen/one.cfg"; echo "INVARIANT Inv_Lock_SomeoneCanMove" >>"$f/gen/one.cfg"; tlc "$f/gen" UseOps one.cfg one.txt
grep -q 'Invariant Inv_Lock_SomeoneCanMove is violated' "$f/gen/one.txt" || { tail -20 "$f/gen/one.txt"; fail "TLC does not report SomeoneCanMove violated on the failing variant"; }
gs="$(grep -oE '[0-9]+ distinct states found' "$f/gen/show.txt" | cut -d' ' -f1)"
[ "$gs" = 5 ] || fail "TLC finds $gs distinct states of the generated spec, the judge 5"
echo "  the failing variant: 5 states, the same oclIsEnabled()/ENABLED and invariant verdicts in USE, the generated spec and the judge"
echo "U7 OK"
