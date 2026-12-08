#!/usr/bin/env bash
# Phase S, unit U5: USE's Map(K, V) attribute as a TLA+ function. Map{k |-> v} is k :> v, a literal
# with several pairs is the @@ of its pairs with the last value of a key first, m->put(k, v) is
# (k :> v) @@ m (EXCEPT alone leaves m unchanged on a new key in TLC), m->get(k) is
# IF k \in DOMAIN m THEN m[k] ELSE Undef and m->keys() is DOMAIN m. On the toy u5/map.use, the
# state machine of the hand-written judge u5/MapAttr.tla, USE over every sequence of two steps,
# the generated spec and the judge reach the same 12 values of pc. get on a missing key is
# undefined in USE and Undef in the generated spec. Two mutant translators, patched in copies of the
# source in the out dir, change the values: put as EXCEPT alone, and put that drops the old keys.
# Usage: analysis/phase-s/run-u5.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
tla="$TLA2TOOLS"; fork="$USE_FORK"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }
proj() { python3 -I "$here/u5/project.py" "$@"; }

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
put='"((" + n[1] + " :> " + n[2] + ") @@ " + n[0] + ")"'
mutant except "$put" '"[" + n[0] + " EXCEPT ![" + n[1] + "] = " + n[2] + "]"'  # EXCEPT alone: a new key is lost
mutant drop "$put" '"(" + n[1] + " :> " + n[2] + ")"'                          # put drops the old keys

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
show() { # <spec dir>: TLC prints pc in each distinct state of st (VIEW st drops last, the step taken)
  cat >"$1/PerState.tla" <<'TLA'
---- MODULE PerState ----
EXTENDS UseOps, TLC
ShowPc == PrintT(st.att["Sys::pc"][CHOOSE o \in st.objs : TRUE])
StOnly == st
====
TLA
  { grep -v '^INVARIANT' "$1/UseOps.cfg"; echo "INVARIANT ShowPc"; echo "VIEW StOnly"; } >"$1/PerState.cfg"
  tlc "$1" PerState PerState.cfg show.txt
  grep -q 'No error has been found' "$1/show.txt" || { tail -20 "$1/show.txt"; fail "TLC with ShowPc on $1"; }
}

echo "== 2. the generated spec: no refusal, put as @@, get guarded by DOMAIN, the invariants hold"
d="$out/m"; mkdir -p "$d"; cp "$here/u5/map.use" "$d/"
gen "$d" map.use gen
grep -q ' 0 refused' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "the toy has refused rows"; }
grep -qE '\(\(a_[0-9]+ :> a_[0-9]+\) @@ a_[0-9]+\)' "$d/gen/UseOps.tla" || fail "put is not written as (k :> v) @@ m"
grep -qE 'IF a_[0-9]+ \\in DOMAIN a_[0-9]+ THEN a_[0-9]+\[a_[0-9]+\] ELSE Undef' "$d/gen/UseOps.tla" || fail "get is not guarded by DOMAIN"
grep -q 'EXCEPT !.s.att\["Sys::pc"\]\[o_[0-9]*\] = (LET a_[0-9]* == 1 a_[0-9]* == "a"' "$d/gen/UseOps.tla" || fail "setup does not write Map{1 |-> 'a'}"
grep -q 'No error has been found' "$d/gen/tlc.txt" || { tail -20 "$d/gen/tlc.txt"; fail "TLC finds an error in the generated spec"; }
echo "  $(head -1 "$d/gen-msg.txt"); TLC: the 5 invariants (missing: get(3) = Undef) hold"

echo "== 3. the judge MapAttr.tla: 12 distinct states, TypeOK and PutIsExcept hold"
mkdir -p "$d/judge"; cp "$here/u5/MapAttr.tla" "$here/u5/MapAttr.cfg" "$d/judge/"
tlc "$d/judge" MapAttr MapAttr.cfg tlc.txt
grep -q 'No error has been found' "$d/judge/tlc.txt" || { tail -20 "$d/judge/tlc.txt"; fail "TLC on the judge"; }
grep -q ' 12 distinct states found' "$d/judge/tlc.txt" || fail "the judge does not reach 12 distinct states"
printf -- '---- MODULE JShow ----\nEXTENDS MapAttr, TLC\nShow == PrintT(pc)\n====\n' >"$d/judge/JShow.tla"
printf 'INIT Init\nNEXT Next\nINVARIANT Show\n' >"$d/judge/JShow.cfg"
tlc "$d/judge" JShow JShow.cfg show.txt
proj tlc "$d/judge/show.txt" >"$d/judge.txt"
[ "$(wc -l <"$d/judge.txt")" = 12 ] || fail "the judge projects to $(wc -l <"$d/judge.txt") values, not 12"
echo "  the judge: 12 distinct states, 12 values of pc"

echo "== 4. the generated spec: the same 12 values of pc in 12 distinct states"
show "$d/gen"; proj tlc "$d/gen/show.txt" >"$d/gen.txt"
cmp -s "$d/gen.txt" "$d/judge.txt" || { diff "$d/gen.txt" "$d/judge.txt"; fail "the generated spec differs from the judge"; }
gs="$(grep -oE '[0-9]+ distinct states found' "$d/gen/show.txt" | cut -d' ' -f1)"
[ "$gs" = 12 ] || fail "TLC finds $gs distinct states of the generated spec, the judge 12"
echo "  the generated spec: $gs distinct states, the judge's 12 values"

echo "== 5. USE: every sequence of two steps gives the same 12 values; get(3) is undefined; check holds"
bash "$here/u5/states.sh" >"$d/states.cmd"
(cd "$d" && usecmd map.use states.cmd) >"$d/use.txt"
proj use "$d/use.txt" >"$d/use-rows.txt"
cmp -s "$d/use-rows.txt" "$d/judge.txt" || { diff "$d/use-rows.txt" "$d/judge.txt"; fail "USE differs from the judge"; }
objs="$(grep -c '^!create' "$d/states.cmd")"
[ "$(grep -c '^-> null : OclVoid$' "$d/use.txt")" = "$objs" ] || { grep -v '^-> Map' "$d/use.txt" | head -20; fail "get(3) is not undefined in each of the $objs USE states"; }
[ "$(grep -c 'Sys::[a-zA-Z]*.: OK' "$d/use.txt")" = 5 ] || { grep -i 'invariant' "$d/use.txt"; fail "USE's check of the 5 invariants"; }
echo "  USE: $objs runs, the judge's 12 values, get(3) undefined in each, the 5 invariants OK"

echo "== 6. the broken variants change the values"
for m in except drop; do
  gen "$d" map.use gen-$m "$out/$m-use"; show "$d/gen-$m"; proj tlc "$d/gen-$m/show.txt" >"$d/gen-$m.txt"
  cmp -s "$d/gen-$m.txt" "$d/judge.txt" && fail "the mutant $m gives the judge's values"
  echo "  $m: $(wc -l <"$d/gen-$m.txt") values, $(comm -13 "$d/gen-$m.txt" "$d/judge.txt" | wc -l) of the judge's missing"
done
echo "U5 OK"
