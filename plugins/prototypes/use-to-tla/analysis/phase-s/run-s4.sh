#!/usr/bin/env bash
# Phase S, unit S4: a call statement to an unlabelled operation, inlined in the caller's step as a
# PlusCal macro is. USE decides the invariant of s4/s4.use; the generated spec and the
# hand-written s4/Judge.tla (a PlusCal algorithm with a macro) must agree with USE and reach the
# same number of (n, m, k) states; a mutant that swaps the inlined arguments must fail.
# Usage: analysis/phase-s/run-s4.sh <out dir>
# USE_FORK, USE_RELEASE and TLA2TOOLS as for run-d2.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; fork="${USE_FORK:?set USE_FORK}"; rel="${USE_RELEASE:?set USE_RELEASE}"; tla="${TLA2TOOLS:?set TLA2TOOLS}"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }

echo "== 0. build the fork, a USE home with its jars, and the translator against it"
if [ ! -f "$fork/use-core/target/use-core-7.5.0.jar" ] || [ ! -f "$fork/use-gui/target/use-gui.jar" ]; then
  (cd "$fork" && { mvn -q -B -o -pl use-core,use-gui -am package -DskipTests || mvn -q -B -pl use-core,use-gui -am package -DskipTests; } >"$out/mvn.txt" 2>&1)
fi
cp -r "$rel" "$out/use"
cp "$fork/use-core/target/use-core-7.5.0.jar" "$out/use/lib/"
cp "$fork/use-gui/target/use-gui.jar" "$out/use/lib/use-gui.jar"
rm -f "$out/use/lib/plugins"/ModelValidatorPlugin*.jar "$out/use/lib/plugins"/use2tla*.jar
cp -r "$out/use" "$out/use-mut"
"$tr/build.sh" "$out/use" >"$out/build.txt" 2>&1
cp "$tr/build/use2tla.jar" "$out/use/lib/plugins/"
# The broken variant: a copy of the translator source whose inlined call passes the arguments in
# reverse order, built into its own USE home. The source under $tr is not touched.
mkdir "$out/mut-tr"; cp -r "$tr/build.sh" "$tr/plugin" "$out/mut-tr/"
ops="$out/mut-tr/plugin/src/org/tzi/use/plugin/tla/Ops.java"
grep -q 'i >= 0 ? args.get(i) : "Undef"' "$ops" || fail "the mutation site is missing from Ops.java"
sed -i 's/i >= 0 ? args.get(i) : "Undef"/i >= 0 ? args.get(ps.size() - 1 - i) : "Undef"/' "$ops"
"$out/mut-tr/build.sh" "$out/use-mut" >"$out/build-mut.txt" 2>&1
cp "$out/mut-tr/build/use2tla.jar" "$out/use-mut/lib/plugins/"
mkdir "$out/w"; cp "$here"/s4/s4.use "$here"/s4/Judge.tla "$out/w/"; cd "$out/w"

usecmd() { # <cmd file> [USE home]
  timeout 300 java -Djava.awt.headless=true -jar "${2:-$out/use}/lib/use-gui.jar" -nogui -nr s4.use "$1" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlaops() { # <out dir> [USE home]
  printf 'tlaops model %s\nexit\n' "$out/w/$1" >"gen-$1.cmd"
  usecmd "gen-$1.cmd" "${2:-$out/use}" | grep 'tlaops:' | sed "s|$out/||g" || true
}
tlc() { # <dir> <module> <cfg> <log>
  (cd "$1" && java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}
states() { grep -E 'distinct states found' "$1" | sed -E 's/.* ([0-9]+) distinct states found.*/\1/'; }

echo "== 1. USE: the invariant holds after the call"
printf '!create c1 : C\n!c1.run()\ncheck -d\n!c1.run()\ncheck -d\n?c1.n\n?c1.m\n?c1.k\nexit\n' >use.cmd
usecmd use.cmd >use.txt
grep -E 'checked [0-9]+ invariant' use.txt | sed 's/^/  /'
grep -c 'checked 1 invariant.*, 0 failures' use.txt | grep -q '^2$' || { cat use.txt; fail "USE does not hold the invariant"; }
[ "$(grep -E '^-> [0-9]+ : Integer' use.txt | tr -d '\n')" = '-> 1 : Integer-> 2 : Integer-> 3 : Integer' ] || { cat use.txt; fail "USE gives other values for n, m, k"; }

echo "== 2. the generated spec: no refusal, SANY and TLC accept it, no invariant fails"
tlaops gen | sed 's/^/  /' >gen-msg.txt; cat gen-msg.txt
nref=$(grep -cE '	refused' gen/ops.tsv || true); echo "  refused rows in ops.tsv: $nref"
[ "$nref" = 0 ] || fail "the model has refused rows"
(cd gen && java -cp "$tla" tla2sany.SANY UseOps.tla >sany.txt 2>&1) || { tail -20 gen/sany.txt; fail "SANY rejects the spec"; }
grep -qE 'rror' gen/sany.txt && { tail -20 gen/sany.txt; fail "SANY reports an error"; }
# The states the model reaches, seen through the objects and (n, m, k) only: the spec's bookkeeping
# variables are hidden by a view, so that the count compares with the judge's.
cp -r gen gen-view
cat >>gen-view/UseOps.tla <<'EOV'
ViewNMK == <<st.objs, st.att["C::n"], st.att["C::m"], st.att["C::k"]>>
EOV
sed -i '0,/^====*$/{/^====*$/d}' gen-view/UseOps.tla; echo '====' >>gen-view/UseOps.tla
echo 'VIEW ViewNMK' >>gen-view/UseOps.cfg
tlc gen UseOps UseOps.cfg tlc.txt
grep -q 'No error has been found' gen/tlc.txt || { tail -20 gen/tlc.txt; fail "TLC finds an error in the generated spec"; }
grep -q 'helper' gen/UseOps.tla || fail "the spec does not mention the callee"
tlc gen-view UseOps UseOps.cfg tlc.txt
grep -q 'No error has been found' gen-view/tlc.txt || { tail -20 gen-view/tlc.txt; fail "TLC finds an error in the viewed spec"; }
gs=$(states gen-view/tlc.txt); echo "  generated spec: $gs states seen through (objects, n, m, k)"

echo "== 3. the judge: Judge.tla, a PlusCal algorithm with a macro; TLC accepts it, same state count"
mkdir j; cp Judge.tla j/
(cd j && java -cp "$tla" pcal.trans Judge.tla >pcal.txt 2>&1) || { tail -20 j/pcal.txt; fail "the PlusCal translator rejects Judge.tla"; }
# pcal.trans rewrites the cfg file, so it is written after the translation.
printf 'SPECIFICATION Spec\nVIEW ViewNMK\nINVARIANT Inv\nCHECK_DEADLOCK FALSE\n' >j/Judge.cfg
tlc j Judge Judge.cfg judge.txt
grep -q 'No error has been found' j/judge.txt || { tail -20 j/judge.txt; fail "TLC rejects Judge.tla"; }
js=$(states j/judge.txt); echo "  judge: $js states"
[ -n "$gs" ] && [ "$gs" = "$js" ] || fail "state counts differ: generated '$gs', judge '$js'"
# The judge can fail: with k := 4 after the call, TLC reports a violation of Inv.
mkdir jb; sed 's/k := 3;/k := 4;/; s/MODULE Judge/MODULE JudgeBad/; s/algorithm Judge/algorithm JudgeBad/' Judge.tla >jb/JudgeBad.tla
(cd jb && java -cp "$tla" pcal.trans JudgeBad.tla >pcal.txt 2>&1) || { tail -20 jb/pcal.txt; fail "the PlusCal translator rejects JudgeBad.tla"; }
printf 'SPECIFICATION Spec\nVIEW ViewNMK\nINVARIANT Inv\nCHECK_DEADLOCK FALSE\n' >jb/JudgeBad.cfg
tlc jb JudgeBad JudgeBad.cfg judge.txt
grep -qE 'Invariant Inv is violated' jb/judge.txt || { tail -20 jb/judge.txt; fail "the judge does not reject k = 4"; }
echo "  JudgeBad (k := 4): Invariant Inv is violated"

echo "== 4. the broken variant: the inlined call passes b before a"
tlaops mut "$out/use-mut" | sed 's/^/  /'
tlc mut UseOps UseOps.cfg tlc.txt
grep -qE 'Invariant .* is violated' mut/tlc.txt || { tail -20 mut/tlc.txt; fail "the mutant is not caught"; }
grep -E 'Invariant .* is violated' mut/tlc.txt | head -3 | sed 's/^/  /'
echo "== S4 verdicts: all present"
