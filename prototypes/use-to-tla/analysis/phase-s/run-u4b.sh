#!/usr/bin/env bash
# Phase S, unit U4b: OCL's S->any(x | p) on a Set or a Bag, written by the translator as
# IF \E x \in S : p THEN CHOOSE x \in S : p ELSE Undef. CHOOSE may pick another match than USE, so
# the unit claims agreement only for properties whose value does not depend on the element picked.
# On the toy u4b/pick.use, a worker adds 1..3 to s one element per step and stores in ok whether
# s->any(x | x > 1) is above 1; USE, the generated spec and the hand-written judge u4b/Pick.tla reach
# the same states (s, ok, pc), and the toy's invariants, which use any on a Set and on a Bag, hold
# in every state for USE's check and for TLC. An empty match gives Undef on both sides, and USE
# prints it as undefined. Whether the two pick the same element is measured and printed, not
# asserted. The probe expr:op_choose_any_set translates. A mutant translator without the IF guard,
# patched in a copy of the source in the out dir, makes TLC fail on the empty match.
# Usage: analysis/phase-s/run-u4b.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
tla="$TLA2TOOLS"; fork="$USE_FORK"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }
proj() { python3 -I "$here/u4b/project.py" "$@"; }

echo "== 1. build: the fork's USE home, the translator and the mutant"
if [ ! -f "$fork/use-core/target/use-core-7.5.0.jar" ] || [ ! -f "$fork/use-gui/target/use-gui.jar" ]; then
  (cd "$fork" && { mvn -q -B -o -pl use-core,use-gui -am package -DskipTests || mvn -q -B -pl use-core,use-gui -am package -DskipTests; } >"$out/mvn.txt" 2>&1)
fi
use="$out/use"; cp -r "$USE_RELEASE" "$use"
cp "$fork/use-core/target/use-core-7.5.0.jar" "$use/lib/"; cp "$fork/use-gui/target/use-gui.jar" "$use/lib/use-gui.jar"
rm -f "$use/lib/plugins"/ModelValidatorPlugin*.jar "$use/lib/plugins"/use2tla*.jar
"$tr/build.sh" "$use" >"$out/build.txt" 2>&1 || { tail "$out/build.txt"; fail "the translator does not build"; }
cp "$tr/build/use2tla.jar" "$use/lib/plugins/"
# The mutant: the IF guard dropped, so CHOOSE is taken even when no element matches.
mkdir "$out/noguard-tr"; cp -r "$tr/plugin" "$tr/build.sh" "$out/noguard-tr/"
python3 -I -c 'import sys
p = sys.argv[1]; old = "ELSE IF \\\\E \" + v"; s = open(p).read()
if s.count(old) != 1: sys.exit("the mutant does not apply")
open(p, "w").write(s.replace(old, "ELSE IF TRUE \\\\/ \\\\E \" + v"))' "$out/noguard-tr/plugin/src/org/tzi/use/plugin/tla/Translator.java"
cp -r "$use" "$out/noguard-use"; rm -f "$out/noguard-use/lib/plugins"/use2tla*.jar
"$out/noguard-tr/build.sh" "$out/noguard-use" >"$out/noguard-build.txt" 2>&1 || { tail "$out/noguard-build.txt"; fail "the mutant does not build"; }
cp "$out/noguard-tr/build/use2tla.jar" "$out/noguard-use/lib/plugins/"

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

echo "== 2. the generated spec: no refusal, CHOOSE under its guard, TLC finds no violated invariant"
d="$out/w"; mkdir -p "$d"; cp "$here/u4b/pick.use" "$d/"
gen "$d" pick.use gen
grep -q ' 0 refused' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "the toy has refused rows"; }
grep -qE 'IF \\E v_[0-9]+ \\in .* = TRUE THEN CHOOSE v_[0-9]+ \\in .* = TRUE ELSE Undef\)' "$d/gen/UseOps.tla" || fail "the spec lacks the guarded CHOOSE"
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

echo "== 5. an empty match gives Undef on both sides, and USE prints it as undefined (null)"
for st in '{},U,A' '{1},U,B'; do
  for v in "$jv" "$gv" "$uv"; do case " $v " in *" $st "*) ;; *) fail "the state $st is missing from {$v}";; esac; done
done
printf '?Set{1}->any(x | x > 1)\n?Bag{1, 1}->any(x | x > 1)\n?Set{1}->any(x | x > 1).isUndefined()\n?Set{1, 2}->any(x | x > 1)\nexit\n' >"$d/empty.cmd"
(cd "$d" && usecmd pick.use empty.cmd) >"$d/empty.txt"
[ "$(grep -c -- '-> null : OclVoid' "$d/empty.txt")" = 2 ] && grep -q -- '-> true : Boolean' "$d/empty.txt" || { cat "$d/empty.txt"; fail "USE does not print an empty match as undefined"; }
grep -q -- '-> 2 : Integer' "$d/empty.txt" || { cat "$d/empty.txt"; fail "USE: Set{1, 2}->any(x | x > 1)"; }
echo "  s = {} and s = {1}: ok undefined in USE, the generated spec and the judge; USE prints the value as 'null : OclVoid', and isUndefined() as true"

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

echo "== 8. the broken variant: without the IF guard, TLC fails on the empty match"
gen "$d" pick.use gen-noguard "$out/noguard-use"
grep -q 'No error has been found' "$d/gen-noguard/tlc.txt" && fail "the mutant without the guard passes TLC"
grep -q 'CHOOSE' "$d/gen-noguard/tlc.txt" || { tail -20 "$d/gen-noguard/tlc.txt"; fail "the mutant fails for another reason than CHOOSE"; }
echo "  no guard: TLC stops: $(grep -m1 -i 'choose' "$d/gen-noguard/tlc.txt" | cut -c1-120)"
echo "U4b OK"
