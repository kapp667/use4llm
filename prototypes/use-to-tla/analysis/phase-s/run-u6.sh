#!/usr/bin/env bash
# Phase S, unit U6: USE's s->functions(t), the set of all total maps from s to t, as TLA+'s [s -> t],
# with ->exists, ->forAll and ->includes over it as \E, \A and \in. A set that holds an undefined
# element gives Undef, as in USE, never a bare [s -> t]. On the toy u6/funset.use, the state machine
# of the hand-written judge u6/FunSet.tla, USE over every sequence of two steps, the generated spec
# and the judge reach the same 4 values of pc with the same verdict of the invariant firstA. total
# and member hold in TLC and in USE's check; firstA fails in both. Two mutant translators, patched in
# copies of the source in the out dir, change a verdict: [s -> t] less one map, and the partial maps.
# Usage: analysis/phase-s/run-u6.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
tla="$TLA2TOOLS"; fork="$USE_FORK"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }
proj() { python3 -I "$here/u6/project.py" "$@"; }

echo "== 1. build: the fork's USE home, the translator and the mutants"
if [ ! -f "$fork/use-core/target/use-core-7.5.0.jar" ] || [ ! -f "$fork/use-gui/target/use-gui.jar" ]; then
  (cd "$fork" && { mvn -q -B -o -pl use-core,use-gui -am package -DskipTests || mvn -q -B -pl use-core,use-gui -am package -DskipTests; } >"$out/mvn.txt" 2>&1)
fi
use="$out/use"; cp -r "$USE_RELEASE" "$use"
cp "$fork/use-core/target/use-core-7.5.0.jar" "$use/lib/"; cp "$fork/use-gui/target/use-gui.jar" "$use/lib/use-gui.jar"
rm -f "$use/lib/plugins"/ModelValidatorPlugin*.jar "$use/lib/plugins"/use2tla*.jar
"$tr/build.sh" "$use" >"$out/build.txt" 2>&1 || { tail "$out/build.txt"; fail "the translator does not build"; }
cp "$tr/build/use2tla.jar" "$use/lib/plugins/"
mutant() { # <name> <old> <new>: a translator with the old text replaced once, in $out/<name>-use
  mkdir "$out/$1-tr"; cp -r "$tr/plugin" "$tr/build.sh" "$out/$1-tr/"
  python3 -I -c 'import sys
p, old, new = sys.argv[1:]; s = open(p).read()
if s.count(old) != 1: sys.exit("the mutant does not apply: " + old)
open(p, "w").write(s.replace(old, new))' "$out/$1-tr/plugin/src/org/tzi/use/plugin/tla/Translator.java" "$2" "$3"
  cp -r "$use" "$out/$1-use"; rm -f "$out/$1-use/lib/plugins"/use2tla*.jar
  "$out/$1-tr/build.sh" "$out/$1-use" >"$out/$1-build.txt" 2>&1 || { tail "$out/$1-build.txt"; fail "the mutant $1 does not build"; }
  cp "$out/$1-tr/build/use2tla.jar" "$out/$1-use/lib/plugins/"
}
fs='"[" + n[0] + " -> " + n[1] + "]"'
mutant less "$fs" '"([" + n[0] + " -> " + n[1] + "] \\ {CHOOSE f \\in [" + n[0] + " -> " + n[1] + "] : TRUE})"'  # one map missing
mutant partial "$fs" '"UNION {[d -> " + n[1] + "] : d \\in SUBSET " + n[0] + "}"'                                     # the partial maps too

usecmd() { # <model> <cmd file> [USE home]
  timeout 900 java -Djava.awt.headless=true -jar "${3:-$use}/lib/use-gui.jar" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlc() { # <dir> <module> <cfg> <log>
  (cd "$1" && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}
gen() { # <dir> <model> <out name> [USE home]: tlaops, then TLC on the spec
  printf 'tlaops model %s\nexit\n' "$1/$3" >"$1/$3.cmd"
  (cd "$1" && usecmd "$2" "$3.cmd" "${4:-}") | grep 'tlaops:' | sed "s|$out/||g" >"$1/$3-msg.txt" || true
  [ -f "$1/$3/UseOps.tla" ] && tlc "$1/$3" UseOps UseOps.cfg tlc.txt || true
}
show() { # <spec dir>: TLC prints <<pc, firstA>> in each distinct state of st, total and member checked
  cat >"$1/PerState.tla" <<'TLA'
---- MODULE PerState ----
EXTENDS UseOps, TLC
ShowPc == PrintT(<<st.att["Sys::pc"][CHOOSE o \in st.objs : TRUE], Inv_Sys_firstA_value(st)>>)
StOnly == st
====
TLA
  { grep -v '^INVARIANT' "$1/UseOps.cfg"; printf 'INVARIANT Inv_Sys_total\nINVARIANT Inv_Sys_member\nINVARIANT ShowPc\nVIEW StOnly\n'; } >"$1/PerState.cfg"
  tlc "$1" PerState PerState.cfg show.txt
}

echo "== 2. the generated spec: no refusal, functions as a guarded [s -> t], firstA fails in TLC"
d="$out/m"; mkdir -p "$d"; cp "$here/u6/funset.use" "$d/"
gen "$d" funset.use gen
grep -q ' 0 refused' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "the toy has refused rows"; }
grep -qE 'IF Undef \\in a_[0-9]+ \\/ Undef \\in a_[0-9]+ THEN Undef ELSE .* ELSE \[a_[0-9]+ -> a_[0-9]+\]' "$d/gen/UseOps.tla" || fail "functions is not a guarded [s -> t]"
grep -q 'Invariant Inv_Sys_firstA is violated' "$d/gen/tlc.txt" || { tail -20 "$d/gen/tlc.txt"; fail "TLC does not find firstA violated"; }
echo "  $(head -1 "$d/gen-msg.txt"); TLC: firstA is violated"

echo "== 3. the judge FunSet.tla: its ASSUMEs hold, 4 distinct states, TypeOK holds"
mkdir -p "$d/judge"; cp "$here/u6/FunSet.tla" "$here/u6/FunSet.cfg" "$d/judge/"
tlc "$d/judge" FunSet FunSet.cfg tlc.txt
grep -q 'No error has been found' "$d/judge/tlc.txt" || { tail -20 "$d/judge/tlc.txt"; fail "TLC on the judge"; }
grep -q ' 4 distinct states found' "$d/judge/tlc.txt" || fail "the judge does not reach 4 distinct states"
printf -- '---- MODULE JShow ----\nEXTENDS FunSet, TLC\nShow == PrintT(<<pc, \\E f \\in Funs : f = pc /\\ f[1] = "a">>)\n====\n' >"$d/judge/JShow.tla"
printf 'INIT Init\nNEXT Next\nINVARIANT Show\n' >"$d/judge/JShow.cfg"
tlc "$d/judge" JShow JShow.cfg show.txt
proj tlc "$d/judge/show.txt" >"$d/judge.txt"
[ "$(wc -l <"$d/judge.txt")" = 4 ] || fail "the judge projects to $(wc -l <"$d/judge.txt") pairs, not 4"
echo "  the judge: 4 distinct states, 4 pairs of pc and firstA"

echo "== 4. the generated spec: the judge's 4 pairs in 4 distinct states; total and member hold"
show "$d/gen"
grep -q 'No error has been found' "$d/gen/show.txt" || { tail -20 "$d/gen/show.txt"; fail "TLC finds total or member violated"; }
proj tlc "$d/gen/show.txt" >"$d/gen.txt"
cmp -s "$d/gen.txt" "$d/judge.txt" || { diff "$d/gen.txt" "$d/judge.txt"; fail "the generated spec differs from the judge"; }
gs="$(grep -oE '[0-9]+ distinct states found' "$d/gen/show.txt" | cut -d' ' -f1)"
[ "$gs" = 4 ] || fail "TLC finds $gs distinct states of the generated spec, the judge 4"
echo "  the generated spec: $gs distinct states, the judge's 4 pairs"

echo "== 5. USE: every sequence of two steps gives the judge's 4 pairs; check: total, member OK, firstA FAILED"
q="Set{1, 2}->functions(Set{'a', 'b'})->exists(f | f = SELF.pc and f->get(1) = 'a')"
{ n=0; steps=(); for k in 1 2; do for v in a b z; do steps+=("$k, '$v'"); done; done
  obj() { n=$((n + 1)); echo "!create s$n : Sys"; echo "!s$n.setup()"; for s in "$@"; do echo "!s$n.step($s)"; done
    echo "? s$n.pc"; echo "? ${q//SELF/s$n}"; }
  obj; for a in "${steps[@]}"; do obj "$a"; for b in "${steps[@]}"; do obj "$a" "$b"; done; done
  echo check; echo exit; } >"$d/states.cmd"
(cd "$d" && usecmd funset.use states.cmd) >"$d/use.txt"
proj use "$d/use.txt" >"$d/use-rows.txt"
cmp -s "$d/use-rows.txt" "$d/judge.txt" || { diff "$d/use-rows.txt" "$d/judge.txt"; fail "USE differs from the judge"; }
objs="$(grep -c '^!create' "$d/states.cmd")"
[ "$(grep -cE '^-> (true|false) : Boolean$' "$d/use.txt")" = "$objs" ] || fail "USE does not give firstA a verdict in each of the $objs states"
grep -qE 'Sys::total.: OK' "$d/use.txt" && grep -qE 'Sys::member.: OK' "$d/use.txt" && grep -qE 'Sys::firstA.: FAILED' "$d/use.txt" \
  || { grep -i 'invariant' "$d/use.txt"; fail "USE's check of total, member and firstA"; }
echo "  USE: $objs runs, the judge's 4 pairs, total and member OK, firstA FAILED"

echo "== 6. the broken variants change a verdict"
for m in less partial; do
  gen "$d" funset.use gen-$m "$out/$m-use"; show "$d/gen-$m"; proj tlc "$d/gen-$m/show.txt" >"$d/gen-$m.txt"
  if grep -q 'No error has been found' "$d/gen-$m/show.txt" && cmp -s "$d/gen-$m.txt" "$d/judge.txt"; then fail "the mutant $m gives the judge's verdicts"; fi
  echo "  $m: $(grep -oE 'Invariant [A-Za-z_]+ is violated' "$d/gen-$m/show.txt" || echo "no violation"), $(wc -l <"$d/gen-$m.txt") pairs"
done
echo "== 7. empty sets: {}->functions({}) is {<<>>}, size 1, in USE and in TLC (no 0^0 in the size guard)"
e="$out/empty"; mkdir -p "$e"; cp "$here/u6/empty.use" "$e/"
gen "$e" empty.use gen
printf 'check\nexit\n' >"$e/check.cmd"
(cd "$e" && usecmd empty.use check.cmd) >"$e/use.txt"
grep -qE 'Sys::c.: OK' "$e/use.txt" || { cat "$e/use.txt"; fail "USE does not hold the empty-set invariant"; }
grep -q 'No error has been found' "$e/gen/tlc.txt" || { tail -20 "$e/gen/tlc.txt"; fail "TLC does not hold the empty-set invariant"; }
echo "  USE and TLC: the invariant holds"
echo "U6 OK"
