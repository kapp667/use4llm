#!/usr/bin/env bash
# Phase S, unit U9c: the model's own refinement map. From `refines atomic` and its `map C::a = e`
# lines, with no settings line, the translator writes the U9a multiprocess spec plus
# `Abs == INSTANCE <Name>Atomic WITH st <- <the mapped state>` and `Refines == Abs!Spec`, the cfg
# `PROPERTY Refines`, and <Name>Atomic.tla, the atomic reading generated from the same model:
# each process body is one action, its awaits guards, its labels ignored, and Init is the map of
# the concrete Init. On three toys, the U9a lock with the map free = true (u9c/locked.use), the
# same lock with no map (u9c/wrong.use) and the U9a race with last := self (u9c/race.use), TLC on
# the generated pair gives the verdict of the hand-written judges u9c/LockedRight.tla,
# u9c/LockedWrong.tla and u9c/RaceRefines.tla, with the same trace length, and USE refuses the
# last step of TLC's trace with its error. USE runs every sequence of step commands up to a length
# that covers every judge state, one batch per toy, and reaches the states, keeps the steps and
# refuses the steps that the judge does under the action constraint [Abs!Next]_absvars. Refused
# with a message: the clause together with @tla(refines), and a procedure under the clause. Two
# broken variants, patched in copies of the source in the out dir, fail: the map dropped (the lock
# verdict becomes the wrong-map one) and an atomic module whose Next lets any change happen (the
# race no longer violates).
# Usage: analysis/phase-s/run-u9c.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
tla="$TLA2TOOLS"; fork="$USE_FORK"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }
proj() { python3 -I "$here/u9c/project.py" "$@"; }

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
# The map dropped: the concrete side reads every attribute as itself.
mutant nomap TlaOpsCommand.java 'ops.refineMap = rmap;' 'ops.refineMap = null;'
# The atomic module lets any change happen: its Next is TRUE.
mutant anynext Ops.java 'm.append("Next ==\n").append(' 'm.append("Next ==\n").append(atomic ? "  TRUE\n" : '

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
judge() { # <dir> <refinement probe> <abstract variables>: TLC on the probe, and the state graphs of the
  # PlusCal judge alone and under the action constraint that keeps the steps refining the atomic spec
  mkdir -p "$1"; cp "$here/u9a/Locked.tla" "$here/u9c/"*.tla "$1/"
  local base; base="$(sed -n 's/^EXTENDS \(.*\)$/\1/p' "$1/$2.tla")"
  printf 'SPECIFICATION Spec\nPROPERTY Refines\n' >"$1/$2.cfg"
  (cd "$1" && timeout 300 java -cp "$tla" tlc2.TLC -workers 1 -metadir st-r -config "$2.cfg" "$2" </dev/null >tlc.txt 2>&1 || true)
  printf -- '---- MODULE Kept ----\nEXTENDS %s\nOk == [\\E p \\in {"p1", "p2"} : Abs!Run(p)]_%s\n====\n' "$2" "$3" >"$1/Kept.tla"
  printf 'SPECIFICATION Spec\nACTION_CONSTRAINT Ok\n' >"$1/Kept.cfg"; printf 'SPECIFICATION Spec\n' >"$1/Every.cfg"
  (cd "$1" && timeout 300 java -cp "$tla" tlc2.TLC -workers 1 -metadir st-k -dump dot,actionlabels kept -config Kept.cfg Kept </dev/null >kept.txt 2>&1 \
    && timeout 300 java -cp "$tla" tlc2.TLC -workers 1 -metadir st-e -dump dot,actionlabels every -config Every.cfg "$base" </dev/null >every.txt 2>&1) \
    || { tail "$1/kept.txt" "$1/every.txt"; fail "$2: TLC on the judge graphs"; }
}
trace() { # <TLC log>: the processes of the steps of the error trace, Inc1 or Inc2
  sed -n 's/^State [0-9]*: <Step_call_Inc_run_[A-Za-z]*(O_\(Inc[0-9]\)).*/\1/p' "$1"
}
# One toy: <case> <refinement probe> <abstract variables> <verdict>.
toy() {
  local d="$out/w/$1" j="$out/w/$1/judge"; mkdir -p "$d"
  cp "$here/u9c/$1.use" "$d/"; gen "$d" "$1.use" gen
  grep -q ' 0 refused, 0 checks, refines UseOpsAtomic,' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "$1: no refinement written, or refused rows"; }
  grep -q '^Next ==$' "$d/gen/UseOpsAtomic.tla" && grep -qE '^  \\/ \\E self \\in \{o \\in st.objs : st.cls\[o\] \\in \{"Inc"\}\} : Step_call_Inc_run\(self\)$' "$d/gen/UseOpsAtomic.tla" \
    || fail "$1: the atomic module does not run each process body as one step"
  grep -q 'pc' "$d/gen/UseOpsAtomic.tla" && fail "$1: the atomic module has a program counter"
  grep -q '^Atomic == INSTANCE UseOpsAtomic WITH st <- ' "$d/gen/UseOps.tla" && grep -q '^Refines == Atomic!Spec$' "$d/gen/UseOps.tla" || fail "$1: no INSTANCE ... WITH or Refines"
  grep -q '^PROPERTY Refines$' "$d/gen/UseOps.cfg" || fail "$1: the cfg has no PROPERTY Refines"
  judge "$j" "$2" "$3"
  local gv jv; gv="$(grep -hoE 'is violated|No error has been found' "$d/gen/tlc.txt" | head -1)"; jv="$(grep -hoE 'is violated|No error has been found' "$j/tlc.txt" | head -1)"
  [ "$gv" = "$4" ] || { tail -20 "$d/gen/tlc.txt"; fail "$1: TLC on the generated pair: '$gv', expected '$4'"; }
  [ "$jv" = "$4" ] || { tail -20 "$j/tlc.txt"; fail "$2: TLC on the judge: '$jv', expected '$4'"; }
  local n; n="$(proj cmds "$1" "$d/schedules.cmd")"
  (cd "$d" && usecmd "$1.use" schedules.cmd) >"$d/use.txt"
  uv="$(proj use "$1" "$d/use.txt")"; jg="$(proj tlc "$1" "$j/every.dot" "$j/kept.dot")"
  [ -n "$(echo "$jg" | head -1)" ] || fail "$1: no judge state read"
  [ "$uv" = "$jg" ] || { echo "USE:"; echo "$uv"; echo "judge:"; echo "$jg"; fail "$1: USE and the judge differ on the states, the kept steps or the refused steps"; }
  echo "  $1: $(head -1 "$d/gen-msg.txt")"
  echo "  $1: TLC on the generated pair and on the judge $2: $4"
  echo "  $1: $n step sequences in one USE run: USE and the judge reach the same $(echo "$uv" | sed -n 1p | wc -w) states, keep the same $(echo "$uv" | sed -n 2p | wc -w) steps and refuse the same $(echo "$uv" | sed -n 3p | wc -w)"
}
# The error trace of TLC on the generated pair: its length equals the judge's, and USE runs its
# steps and refuses exactly the last one, with its error.
replay() { # <case>
  local d="$out/w/$1" s
  s="$(trace "$d/gen/tlc.txt")"; [ -n "$s" ] || fail "$1: no error trace"
  [ "$(grep -c '^State [0-9]*:' "$d/gen/tlc.txt")" = "$(grep -c '^State [0-9]*:' "$d/judge/tlc.txt")" ] || fail "$1: the generated trace and the judge's differ in length"
  { printf '!create w : World\n!w.setup()\n'; for p in $s; do printf 'step %s\n' "$p"; done; } >"$d/trace.cmd"
  (cd "$d" && usecmd "$1.use" trace.cmd) >"$d/trace.txt"
  [ "$(grep -c 'does not refine atomic' "$d/trace.txt")" = 1 ] || { cat "$d/trace.txt"; fail "$1: USE does not refuse exactly one step of the trace"; }
  local last; last="$(echo "$s" | tail -1)"
  grep -A1 "^trace.cmd> step $last$" "$d/trace.txt" | tail -1 | grep -q "^Error: Step of $last does not refine atomic: " || { cat "$d/trace.txt"; fail "$1: USE does not refuse the last step of the trace"; }
  echo "  $1: TLC's trace has $(echo "$s" | wc -w) steps ($(echo $s)); USE runs them and refuses the last: $(grep 'does not refine atomic' "$d/trace.txt" | cut -c1-110)..."
}

echo "== 2. the lock with the map free = true: no error, and USE keeps every step"
toy locked LockedRight '<<n, TRUE>>' 'No error has been found'
grep -q 'does not refine atomic' "$out/w/locked/use.txt" && fail "locked: USE refuses a step"
grep -q '17 distinct states found' "$out/w/locked/gen/tlc.txt" || fail "locked: the generated pair does not have 17 states"

echo "== 3. the lock with no map: refinement violated at the first acquire, as USE refuses it"
toy wrong LockedWrong '<<n, free>>' 'is violated'
replay wrong

echo "== 4. the race with last := self: refinement violated at the lost update, as USE refuses it"
toy race RaceRefines '<<n, last>>' 'is violated'
replay race

echo "== 5. refused with a message: the clause and @tla(refines) together, a procedure under the clause, and a non-process step under the clause"
d="$out/w/refuse"; mkdir -p "$d"
sed 's/^@tla(init="World::setup", /@tla(init="World::setup", refines="atomic", /' "$here/u9c/locked.use" >"$d/both.use"
cmp -s "$d/both.use" "$here/u9c/locked.use" && fail "both: the annotation was not added"
gen "$d" both.use gen
grep -q 'tlaops: refines atomic is declared by the model and by settings' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "both: no refusal message"; }
echo "  both: $(head -1 "$d/gen-msg.txt")"
{ cat "$here/u9b/proc.use"; printf '\nrefines atomic\n'; } >"$d/proc.use"
gen "$d" proc.use gen2
grep -qE 'tlaops: refines atomic: [A-Za-z]+::[a-z]+ holds a label and is not a process operation' "$d/gen2-msg.txt" || { cat "$d/gen2-msg.txt"; fail "proc: no refusal message"; }
[ ! -f "$d/gen2/UseOps.tla" ] || fail "proc: a spec was written"
echo "  proc: $(head -1 "$d/gen2-msg.txt")"
cp "$here/u9c/bump.use" "$d/bump.use"
gen "$d" bump.use gen3
grep -q "tlaops: refines atomic: step call Counter::bump is not a process operation: the model's refines atomic covers process steps only" "$d/gen3-msg.txt" || { cat "$d/gen3-msg.txt"; fail "bump: no refusal message"; }
[ ! -f "$d/gen3/UseOps.tla" ] || fail "bump: a spec was written"
echo "  bump: $(head -1 "$d/gen3-msg.txt")"

echo "== 6. the broken variants"
d="$out/w/locked"; gen "$d" locked.use gen-nomap "$out/nomap-use"
grep -q 'is violated' "$d/gen-nomap/tlc.txt" || { tail -20 "$d/gen-nomap/tlc.txt"; fail "the map-dropped mutant keeps the lock's verdict"; }
[ "$(trace "$d/gen-nomap/tlc.txt" | wc -l)" = 1 ] || fail "the map-dropped mutant does not fail at the first acquire"
echo "  map dropped: the lock with free = true is violated at the first acquire, the wrong-map verdict. Caught"
d="$out/w/race"; gen "$d" race.use gen-anynext "$out/anynext-use"
grep -q 'No error has been found' "$d/gen-anynext/tlc.txt" || { tail -20 "$d/gen-anynext/tlc.txt"; fail "the any-change mutant still finds the race's violation"; }
echo "  atomic Next lets any change: the race no longer violates, while the judge RaceRefines does. Caught"
echo "U9c OK"
