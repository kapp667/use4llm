#!/usr/bin/env bash
# Phase S, unit S3: flatten as UNION, floor and round of an Integer pow as the Integer power,
# and Bag literals, in the translator. USE decides each invariant of s3/s3.use in every reachable
# state; the generated spec and the hand-written s3/Judge.tla must agree with USE; two mutant
# translators, patched in copies of the source in the out dir (flatten as a plain union, the power
# as a product), must fail.
# Usage: analysis/phase-s/run-s3.sh <out dir>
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
"$tr/build.sh" "$out/use" >"$out/build.txt" 2>&1
cp "$tr/build/use2tla.jar" "$out/use/lib/plugins/"
# The mutants: copies of the translator source, patched by s3/mutate.py.
mkmut() { # <name> <old text> <new text>
  mkdir "$out/mut-$1"; cp -r "$tr/plugin" "$tr/build.sh" "$out/mut-$1/"
  python3 -I "$here/s3/mutate.py" "$out/mut-$1/plugin/src/org/tzi/use/plugin/tla/Translator.java" "$2" "$3"
  cp -r "$out/use" "$out/mut-$1/home"; rm -f "$out/mut-$1/home/lib/plugins"/use2tla*.jar
  "$out/mut-$1/build.sh" "$out/mut-$1/home" >"$out/mut-$1/build.txt" 2>&1
  cp "$out/mut-$1/build/use2tla.jar" "$out/mut-$1/home/lib/plugins/"
}
mkmut union '"UNION (" + n[0] + " \\ {Undef})"' '"(" + n[0] + " \\cup " + n[0] + ")"'
mkmut pow 'n[0] + " ^ " + n[1]);' 'n[0] + " * " + n[1]);'
mkdir "$out/w"; cp "$here"/s3/s3.use "$here"/s3/Judge.tla "$out/w/"; cd "$out/w"

usecmd() { # <cmd file> <USE home>
  timeout 300 java -Djava.awt.headless=true -jar "${2:-$out/use}/lib/use-gui.jar" -nogui -nr s3.use "$1" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlaops() { # <out dir> <USE home>
  printf 'tlaops model %s\nexit\n' "$out/w/$1" >"gen-$1.cmd"
  usecmd "gen-$1.cmd" "${2:-$out/use}" | grep 'tlaops:' | sed "s|$out/||g" || true
}
tlc() { # <dir> <module> <cfg> <log>
  (cd "$1" && java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}

echo "== 1. USE: every invariant of s3.use holds in each of the 3 reachable states"
printf '!create c1 : C\ncheck -d\n!c1.inc()\ncheck -d\n!c1.inc()\ncheck -d\nexit\n' >use.cmd
usecmd use.cmd >use.txt
grep -E 'checked [0-9]+ invariants' use.txt | sed 's/^/  /'
[ "$(grep -c 'checked 27 invariants.*, 0 failures' use.txt)" = 3 ] || { cat use.txt; fail "USE does not hold all 27 invariants in 3 states"; }

echo "== 2. the generated spec: no refusal, SANY and TLC accept it, no invariant fails"
tlaops gen | sed 's/^/  /' >gen-msg.txt; cat gen-msg.txt
nref=$(grep -cE '	refused' gen/ops.tsv || true); echo "  refused rows in ops.tsv: $nref"
[ "$nref" = 0 ] || fail "the model has refused rows"
grep -q 'UNION' gen/UseOps.tla && grep -q ' ^ ' gen/UseOps.tla && grep -q 'BagPlus' gen/UseOps.tla || fail "the spec lacks UNION, the power or a bag sum"
(cd gen && java -cp "$tla" tla2sany.SANY UseOps.tla >sany.txt 2>&1) || { tail -20 gen/sany.txt; fail "SANY rejects the spec"; }
grep -qE 'rror' gen/sany.txt && { tail -20 gen/sany.txt; fail "SANY reports an error"; }
tlc gen UseOps UseOps.cfg tlc.txt
grep -q 'No error has been found' gen/tlc.txt || { tail -20 gen/tlc.txt; fail "TLC finds an error in the generated spec"; }
gstates=$(grep -oE '[0-9]+ distinct states found' gen/tlc.txt | grep -oE '^[0-9]+')
grep -E 'distinct states found|No error' gen/tlc.txt | sed 's/^/  /'

echo "== 3. the judge: Judge.tla states the same values; TLC accepts it, with one state fewer (no creation step)"
printf 'SPECIFICATION Spec\nINVARIANT Inv\nCHECK_DEADLOCK FALSE\n' >Judge.cfg
java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir st-judge -config Judge.cfg Judge </dev/null >judge.txt 2>&1 || true
grep -q 'No error has been found' judge.txt || { tail -20 judge.txt; fail "TLC rejects Judge.tla"; }
jstates=$(grep -oE '[0-9]+ distinct states found' judge.txt | grep -oE '^[0-9]+')
echo "  Judge.tla: the invariant holds in $jstates states; generated spec: $gstates"
[ $((jstates + 1)) = "$gstates" ] || fail "the state counts differ"
# the judge must be able to fail: one wrong power and one wrong bag count
sed 's|/\\ 2 ^ 3 = 8|/\\ 2 ^ 3 = 9|; s/MODULE Judge/MODULE JudgeBad/' Judge.tla >JudgeBad.tla
java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir st-jb -config Judge.cfg JudgeBad </dev/null >judge-bad.txt 2>&1 || true
grep -q 'No error has been found' judge-bad.txt && fail "the judge accepts a wrong power"
sed 's/CopiesIn(1, BagB112) = 2/CopiesIn(1, BagB112) = 3/; s/MODULE Judge/MODULE JudgeBad2/' Judge.tla >JudgeBad2.tla
java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir st-jb2 -config Judge.cfg JudgeBad2 </dev/null >judge-bad2.txt 2>&1 || true
grep -q 'No error has been found' judge-bad2.txt && fail "the judge accepts a wrong bag count"
echo "  a wrong power and a wrong bag count fail the judge"

echo "== 4. the broken variants: flatten as a plain union, and the power as a product, fail"
for m in union pow; do
  tlaops "mut-$m" "$out/mut-$m/home" | sed 's/^/  /'
  tlc "mut-$m" UseOps UseOps.cfg tlc.txt
  grep -qE 'Invariant .* is violated' "mut-$m/tlc.txt" || { tail -20 "mut-$m/tlc.txt"; fail "the $m mutant is not caught"; }
  grep -E 'Invariant .* is violated' "mut-$m/tlc.txt" | head -3 | sed 's/^/  /'
done
echo "== S3 verdicts: all present"
