#!/usr/bin/env bash
# Phase S, unit S2: tuples as TLA+ records, tuple sets, and product as the record set
# [first : A, second : B] in the translator. USE decides each invariant of s2/s2.use in every
# reachable state; the generated spec and the hand-written s2/Judge.tla must agree with USE; a
# mutant translator, patched in a copy of the source in the out dir, that swaps the field names of
# a tuple literal must fail.
# Usage: analysis/phase-s/run-s2.sh <out dir>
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
# The mutant: a copy of the translator source with the field names of a tuple literal reversed.
mkdir "$out/mut-tr"; cp -r "$tr/plugin" "$tr/build.sh" "$out/mut-tr/"
python3 -I - "$out/mut-tr/plugin/src/org/tzi/use/plugin/tla/Translator.java" <<'EOF'
import sys
p = sys.argv[1]; s = open(p).read()
old = 'for (ExpTupleLiteral.Part p : ((ExpTupleLiteral) e).getParts())\n\t\t\t\tsb.append(sb.length() > 1 ? ", " : "").append(p.getName())'
new = 'for (ExpTupleLiteral.Part p : ((ExpTupleLiteral) e).getParts())\n\t\t\t\tsb.append(sb.length() > 1 ? ", " : "").append(((ExpTupleLiteral) e).getParts()[((ExpTupleLiteral) e).getParts().length - 1 - java.util.Arrays.asList(((ExpTupleLiteral) e).getParts()).indexOf(p)].getName())'
if old not in s: sys.exit("the mutant does not apply")
open(p, "w").write(s.replace(old, new))
EOF
cp -r "$out/use" "$out/mut-use"; rm -f "$out/mut-use/lib/plugins"/use2tla*.jar
"$out/mut-tr/build.sh" "$out/mut-use" >"$out/mut-build.txt" 2>&1
cp "$out/mut-tr/build/use2tla.jar" "$out/mut-use/lib/plugins/"
mkdir "$out/w"; cp "$here"/s2/s2.use "$here"/s2/Judge.tla "$out/w/"; cd "$out/w"

usecmd() { # <cmd file> <USE home>
  timeout 300 java -Djava.awt.headless=true -jar "${2:-$out/use}/lib/use-gui.jar" -nogui -nr s2.use "$1" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlaops() { # <out dir> <USE home>
  printf 'tlaops model %s\nexit\n' "$out/w/$1" >"gen-$1.cmd"
  usecmd "gen-$1.cmd" "${2:-$out/use}" | grep 'tlaops:' | sed "s|$out/||g" || true
}
tlc() { # <dir> <module> <cfg> <log>
  (cd "$1" && java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}

echo "== 1. USE: every invariant of s2.use holds in each of the 3 reachable states"
printf '!create c1 : C\ncheck -d\n!c1.inc()\ncheck -d\n!c1.inc()\ncheck -d\nexit\n' >use.cmd
usecmd use.cmd >use.txt
grep -E 'checked [0-9]+ invariants' use.txt | sed 's/^/  /'
[ "$(grep -c 'checked 17 invariants.*, 0 failures' use.txt)" = 3 ] || { cat use.txt; fail "USE does not hold all 17 invariants in 3 states"; }

echo "== 2. the generated spec: no refusal, SANY and TLC accept it, no invariant fails"
tlaops gen | sed 's/^/  /' >gen-msg.txt; cat gen-msg.txt
nref=$(grep -cE '	refused' gen/ops.tsv || true); echo "  refused rows in ops.tsv: $nref"
[ "$nref" = 0 ] || fail "the model has refused rows"
grep -q '|->' gen/UseOps.tla && grep -q '\[first :' gen/UseOps.tla || fail "the spec lacks a record or a record set"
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
echo "  Judge.tla: $(grep -c '^ASSUME' Judge.tla) assumptions and the invariant hold in $jstates states; generated spec: $gstates"
[ $((jstates + 1)) = "$gstates" ] || fail "the state counts differ"
# the judge must be able to fail: one wrong expected value in the invariant, one in an assumption
sed 's/\[lo |-> 1, hi |-> 2\]\.lo = 1/[lo |-> 1, hi |-> 2].lo = 2/; s/MODULE Judge/MODULE JudgeBad/' Judge.tla >JudgeBad.tla
java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir st-jb -config Judge.cfg JudgeBad </dev/null >judge-bad.txt 2>&1 || true
grep -q 'No error has been found' judge-bad.txt && fail "the judge accepts a wrong record value"
sed 's/ASSUME Cardinality(Prod({1, 2}, {3, 4})) = 4/ASSUME Cardinality(Prod({1, 2}, {3, 4})) = 3/; s/MODULE Judge/MODULE JudgeBad2/' Judge.tla >JudgeBad2.tla
java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir st-jb2 -config Judge.cfg JudgeBad2 </dev/null >judge-bad2.txt 2>&1 || true
grep -q 'No error has been found' judge-bad2.txt && fail "the judge accepts a wrong product size"
echo "  a wrong record value and a wrong product size fail the judge"

echo "== 4. the broken variant: a translator that reverses the field names of a tuple literal fails"
tlaops mut "$out/mut-use" | sed 's/^/  /'
tlc mut UseOps UseOps.cfg tlc.txt
grep -qE 'Invariant .* is violated' mut/tlc.txt || { tail -20 mut/tlc.txt; fail "the mutant is not caught"; }
grep -E 'Invariant .* is violated' mut/tlc.txt | head -3 | sed 's/^/  /'
echo "== S2 verdicts: all present"
