#!/usr/bin/env bash
# Phase S, unit U4b: OCL's S->any(x | p) on a Set or a Bag. The translator names the match with
# CHOOSE when exactly one element matches, gives Undef when none does, and makes TLC stop with an
# explicit Assert error when several do, because USE and TLC may pick different elements.
# On the toy u4b/pick.use, a worker adds 1..3 to s one element per step and stores in ok whether
# s->any(x | x > 2) is above 2; only 3 matches, so each any has one match or none. USE, the generated
# spec and the hand-written judge u4b/Pick.tla, which names the match by its uniqueness, reach the
# same states (s, ok, pc), and the toy's invariants, which use any on a Set and on a Bag, hold in
# every state for USE's check and for TLC. An empty match gives Undef on both sides, and USE prints
# it as undefined. On u4b/pickdep.use, an invariant that depends on the pick among three matches,
# USE accepts the model and TLC stops with the several-matches error. The probe
# expr:op_choose_any_set translates. Two mutant translators, patched in copies of the source in the
# out dir, show what each guard does: without the empty-match guard TLC fails on the empty match,
# and without the Cardinality guard TLC reports the pickdep invariant violated in silence.
# Usage: analysis/phase-s/run-u4b.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
tla="$TLA2TOOLS"; fork="$USE_FORK"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }
proj() { python3 -I "$here/u4b/project.py" "$@"; }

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
# No empty-match guard: CHOOSE is taken on zero or one match, so it fails on the empty match.
mutant noguard '" = {} THEN Undef"' '" = {} /\\ FALSE THEN Undef"' '") = 1 THEN CHOOSE "' '") <= 1 THEN CHOOSE "'
# No Cardinality guard: CHOOSE is taken on any number of matches, as before the fix.
mutant nocard '" ELSE IF Cardinality("' '" ELSE IF TRUE \\/ Cardinality("'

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

echo "== 2. the generated spec: no refusal, CHOOSE under its guards, TLC finds no violated invariant"
d="$out/w"; mkdir -p "$d"; cp "$here/u4b/pick.use" "$d/"
gen "$d" pick.use gen
grep -q ' 0 refused' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "the toy has refused rows"; }
grep -qE 'IF m_[0-9]+ = \{\} THEN Undef ELSE IF Cardinality\(m_[0-9]+\) = 1 THEN CHOOSE v_[0-9]+ \\in m_[0-9]+ : TRUE ELSE Assert\(FALSE, "any with several matches' "$d/gen/UseOps.tla" || fail "the spec lacks the guarded CHOOSE"
grep -q 'No error has been found' "$d/gen/tlc.txt" || { tail -20 "$d/gen/tlc.txt"; fail "TLC on the generated spec"; }
echo "  $(head -1 "$d/gen-msg.txt")"
echo "  TLC: $(grep -c '^INVARIANT' "$d/gen/UseOps.cfg") invariants hold, $(grep -oE '[0-9]+ distinct states found' "$d/gen/tlc.txt")"

echo "== 3. USE: every sequence of three steps in one batch, the invariants checked after each step"
n="$(proj cmds "$d/schedules.cmd")"
(cd "$d" && usecmd pick.use schedules.cmd) >"$d/use.txt"
nc="$(grep -cE 'checked 7 invariants.*, 0 failures' "$d/use.txt" || true)"
[ "$nc" = "$((n * 4))" ] || fail "USE: $nc checks without failure, not $((n * 4))"
echo "  USE: $n step sequences, all 7 invariants hold in each of the $nc checks"

echo "== 4. the judge Pick.tla, and the same states (s, ok, pc) in USE, the generated spec and the judge"
mkdir -p "$d/judge"; cp "$here/u4b/Pick.tla" "$here/u4b/Pick.cfg" "$d/judge/"
tlc "$d/judge" Pick Pick.cfg tlc.txt
grep -q 'No error has been found' "$d/judge/tlc.txt" || { tail -20 "$d/judge/tlc.txt"; fail "TLC on the judge"; }
jv="$(proj tlc "$d/judge/graph.dump")"; gv="$(proj tlc "$d/gen/graph.dump")"; uv="$(proj use "$d/use.txt")"
[ "$(echo "$jv" | wc -w)" = 8 ] || fail "the judge reaches $(echo "$jv" | wc -w) states, not 8: {$jv}"
[ "$gv" = "$jv" ] || fail "the generated spec reaches {$gv}, the judge {$jv}"
[ "$uv" = "$jv" ] || fail "USE reaches {$uv}, the judge {$jv}"
echo "  USE, the generated spec and the judge reach the same 8 states {$jv}"

echo "== 5. an empty match gives Undef and one match its element on both sides, and USE prints it as undefined (null)"
for st in '{},U,A' '{1},U,B' '{3},true,B'; do
  for v in "$jv" "$gv" "$uv"; do case " $v " in *" $st "*) ;; *) fail "the state $st is missing from {$v}";; esac; done
done
printf '?Set{1}->any(x | x > 1)\n?Bag{1, 1}->any(x | x > 1)\n?Set{1}->any(x | x > 1).isUndefined()\n?Set{1, 2}->any(x | x > 1)\nexit\n' >"$d/empty.cmd"
(cd "$d" && usecmd pick.use empty.cmd) >"$d/empty.txt"
[ "$(grep -c -- '-> null : OclVoid' "$d/empty.txt")" = 2 ] && grep -q -- '-> true : Boolean' "$d/empty.txt" || { cat "$d/empty.txt"; fail "USE does not print an empty match as undefined"; }
grep -q -- '-> 2 : Integer' "$d/empty.txt" || { cat "$d/empty.txt"; fail "USE: Set{1, 2}->any(x | x > 1)"; }
echo "  s = {3}: ok true everywhere; s = {} and s = {1}: ok undefined in USE, the generated spec and the judge; USE prints the value as 'null : OclVoid', and isUndefined() as true"

echo "== 6. measured, not asserted: does TLC's CHOOSE pick the element USE's any picks?"
uvn="$(proj use "$d/use.txt" n)"; gvn="$(proj tlc "$d/gen/graph.dump" n)"
if [ "$uvn" = "$gvn" ]; then echo "  toy: the same pick in all 8 states {$gvn}"; else echo "  toy: the picks differ: USE {$uvn}, TLC {$gvn}"; fi
sets='{2, 3}|{3, 2, 1}|{17, 33, 100}|{1000, -7, 64, 5}|{40, 7, 19, 2}'
: >"$d/note.cmd"; IFS='|'; for s in $sets; do echo "?Set$s->any(x | x > 1)" >>"$d/note.cmd"; done; unset IFS; echo exit >>"$d/note.cmd"
(cd "$d" && usecmd pick.use note.cmd) | grep -oE -- '-> -?[0-9]+ : Integer' | awk '{print $2}' >"$d/note-use.txt"
{ echo '---- MODULE Note ----'; echo 'EXTENDS Integers, TLC'; IFS='|'
  for s in $sets; do echo "ASSUME PrintT(CHOOSE x \\in $s : x > 1)"; done; unset IFS; echo '===='; } >"$d/Note.tla"
: >"$d/Note.cfg"
(cd "$d" && java -cp "$tla" tlc2.TLC -metadir st-note -config Note.cfg Note </dev/null 2>&1 || true) | grep -E '^-?[0-9]+$' >"$d/note-tlc.txt" || true
IFS='|'; i=1; for s in $sets; do
  u="$(sed -n ${i}p "$d/note-use.txt")"; t="$(sed -n ${i}p "$d/note-tlc.txt")"
  echo "  $s: USE any $u, TLC CHOOSE $t$([ "$u" = "$t" ] && echo ', the same' || echo ', different')"; i=$((i + 1))
done; unset IFS

echo "== 7. the probe expr:op_choose_any_set translates"
pd="$out/probe"; mkdir -p "$pd"
gen "$pd" "$here/../tla-inventory/probes/expr.use" gen
grep -qP '::op_choose_any_set\ttranslated' "$pd/gen/ops.tsv" || { grep op_choose "$pd/gen/ops.tsv" || cat "$pd/gen-msg.txt"; fail "the probe op_choose_any_set is not translated"; }
echo "  $(grep -P '^operation\t.*::op_choose_any_set\t' "$pd/gen/ops.tsv" | cut -f2,3)"

echo "== 8. several matches: USE accepts pickdep.use, TLC stops with the explicit error, not a verdict"
pd2="$out/pickdep"; mkdir -p "$pd2"; cp "$here/u4b/pickdep.use" "$pd2/"
printf '!create w : World\n!w.setup()\ncheck\nexit\n' >"$pd2/check.cmd"
(cd "$pd2" && usecmd pickdep.use check.cmd) >"$pd2/use.txt"
grep -qE 'checked 1 invariant.*, 0 failures' "$pd2/use.txt" || { cat "$pd2/use.txt"; fail "USE does not accept pickdep.use"; }
gen "$pd2" pickdep.use gen
grep -q ' 0 refused' "$pd2/gen-msg.txt" || { cat "$pd2/gen-msg.txt"; fail "pickdep.use has refused rows"; }
grep -q 'any with several matches' "$pd2/gen/tlc.txt" || { tail -20 "$pd2/gen/tlc.txt"; fail "TLC on pickdep does not stop with the several-matches error"; }
grep -qE 'No error has been found|is violated' "$pd2/gen/tlc.txt" && fail "TLC gives a verdict on pickdep"
echo "  USE accepts pickdep; TLC stops: $(grep -m1 'any with several matches' "$pd2/gen/tlc.txt" | cut -c1-120)"

echo "== 9. the broken variants: without the empty-match guard TLC fails on the empty match"
gen "$d" pick.use gen-noguard "$out/noguard-use"
grep -q 'No error has been found' "$d/gen-noguard/tlc.txt" && fail "the mutant without the guard passes TLC"
grep -q 'CHOOSE' "$d/gen-noguard/tlc.txt" || { tail -20 "$d/gen-noguard/tlc.txt"; fail "the mutant fails for another reason than CHOOSE"; }
echo "  no guard: TLC stops: $(grep -m1 -i 'choose' "$d/gen-noguard/tlc.txt" | cut -c1-120)"
gen "$pd2" pickdep.use gen-nocard "$out/nocard-use"
grep -q 'Invariant Inv_Pool_pickDep is violated' "$pd2/gen-nocard/tlc.txt" || { tail -20 "$pd2/gen-nocard/tlc.txt"; fail "the mutant without the Cardinality guard does not violate pickDep"; }
echo "  no Cardinality guard: TLC reports a silent verdict on pickdep: $(grep -m1 'is violated' "$pd2/gen-nocard/tlc.txt")"
echo "U4b OK"
