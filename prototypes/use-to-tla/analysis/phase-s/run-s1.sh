#!/usr/bin/env bash
# Phase S, unit S1: the sequence operators subSequence (Tail, SubSeq), union on sequences (\o)
# and sortedBy (SortSeq) in the translator. USE decides each invariant of s1/s1.use; the generated
# spec and the hand-written s1/Judge.tla must agree with USE; a mutant with an off-by-one SubSeq
# bound must fail.
# Usage: analysis/phase-s/run-s1.sh <out dir>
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
mkdir "$out/w"; cp "$here"/s1/s1.use "$here"/s1/Judge.tla "$out/w/"; cd "$out/w"

usecmd() { # <cmd file> [JAVA_TOOL_OPTIONS]
  JAVA_TOOL_OPTIONS="${2:-}" timeout 300 java -Djava.awt.headless=true -jar "$out/use/lib/use-gui.jar" -nogui -nr s1.use "$1" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlaops() { # <out dir> [JAVA_TOOL_OPTIONS]
  printf 'tlaops model %s\nexit\n' "$out/w/$1" >"gen-$1.cmd"
  usecmd "gen-$1.cmd" "${2:-}" | grep 'tlaops:' | sed "s|$out/||g" || true
}
tlc() { # <dir> <module> <cfg> <log>
  (cd "$1" && java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}

echo "== 1. USE: every invariant of s1.use holds"
printf '!create c1 : C\ncheck -d\nexit\n' >use.cmd
usecmd use.cmd >use.txt
grep -E 'checking invariants|checked [0-9]+ invariants' use.txt | sed 's/^/  /'
grep -q 'checked 15 invariants.*, 0 failures' use.txt || { cat use.txt; fail "USE does not hold all 15 invariants"; }

echo "== 2. the generated spec: no refusal, SANY and TLC accept it, no invariant fails"
tlaops gen | sed 's/^/  /' >gen-msg.txt; cat gen-msg.txt
nref=$(grep -cE '	refused' gen/ops.tsv || true); echo "  refused rows in ops.tsv: $nref"
[ "$nref" = 0 ] || fail "the model has refused rows"
grep -q 'SubSeq(' gen/UseOps.tla && grep -q 'Tail(' gen/UseOps.tla && grep -q ' \\o ' gen/UseOps.tla && grep -q 'SortSeq(' gen/UseOps.tla || fail "the spec lacks Tail, SubSeq, \\o or SortSeq"
(cd gen && java -cp "$tla" tla2sany.SANY UseOps.tla >sany.txt 2>&1) || { tail -20 gen/sany.txt; fail "SANY rejects the spec"; }
grep -qE 'rror' gen/sany.txt && { tail -20 gen/sany.txt; fail "SANY reports an error"; }
tlc gen UseOps UseOps.cfg tlc.txt
grep -q 'No error has been found' gen/tlc.txt || { tail -20 gen/tlc.txt; fail "TLC finds an error in the generated spec"; }
grep -E 'distinct states found|No error' gen/tlc.txt | sed 's/^/  /'

echo "== 3. the judge: Judge.tla states the same values; TLC accepts it"
printf 'SPECIFICATION Spec\n' >Judge.cfg
java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -deadlock -metadir st-judge -config Judge.cfg Judge </dev/null >judge.txt 2>&1 || true
grep -q 'No error has been found' judge.txt || { tail -20 judge.txt; fail "TLC rejects Judge.tla"; }
echo "  Judge.tla: $(grep -c '^ASSUME' Judge.tla) assumptions hold"
# the judge must be able to fail: one wrong expected value
sed 's/^ASSUME SubSeq(<<1, 2, 3>>, 1, 2) = <<1, 2>>/ASSUME SubSeq(<<1, 2, 3>>, 1, 2) = <<1, 2, 3>>/' Judge.tla >JudgeBad.tla
sed -i 's/MODULE Judge/MODULE JudgeBad/' JudgeBad.tla
java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -deadlock -metadir st-jb -config Judge.cfg JudgeBad </dev/null >judge-bad.txt 2>&1 || true
grep -q 'No error has been found' judge-bad.txt && fail "the judge accepts a wrong value"
echo "  a wrong expected value fails the judge"

echo "== 4. the broken variant: SubSeq(s, lo, hi - 1) fails"
tlaops mut "-Dtla.mutant=subseq" | sed 's/^/  /'
tlc mut UseOps UseOps.cfg tlc.txt
grep -qE 'Invariant .* is violated' mut/tlc.txt || { tail -20 mut/tlc.txt; fail "the mutant is not caught"; }
grep -E 'Invariant .* is violated' mut/tlc.txt | head -3 | sed 's/^/  /'
echo "== S1 verdicts: all present"
