#!/usr/bin/env bash
# Phase S, unit U1: Set(T)->powerset(), written by tlaops as TLA+ SUBSET. USE decides each invariant
# of u1/u1.use; the generated spec and the hand-written u1/Judge.tla (SUBSET, Cardinality) must
# agree with USE. USE refuses a receiver of more than 16 elements; the generated spec must stop
# TLC with an Assert on it (u1/limit.use). A mutant that drops the empty set, patched in a copy of
# the source in the out dir, must fail.
# Usage: analysis/phase-s/run-u1.sh <out dir>
# USE_FORK, USE_RELEASE and TLA2TOOLS as for run-s1.sh. Exits 1 when a verdict is missing.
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
# The mutant: a copy of the translator source whose SUBSET drops the empty set.
mkdir "$out/mut-tr"; cp -r "$tr/plugin" "$tr/build.sh" "$out/mut-tr/"
python3 -I - "$out/mut-tr/plugin/src/org/tzi/use/plugin/tla/Translator.java" <<'EOF'
import sys
p = sys.argv[1]; s = open(p).read()
old = 'ELSE SUBSET "\n\t\t\t\t\t\t+ n[0]);'
if s.count(old) != 1: sys.exit("the mutant does not apply")
open(p, "w").write(s.replace(old, 'ELSE (SUBSET " + n[0] + ") \\\\ {{}}");'))
EOF
cp -r "$out/use" "$out/mut-use"; rm -f "$out/mut-use/lib/plugins"/use2tla*.jar
"$out/mut-tr/build.sh" "$out/mut-use" >"$out/mut-build.txt" 2>&1
cp "$out/mut-tr/build/use2tla.jar" "$out/mut-use/lib/plugins/"
mkdir "$out/w"; cp "$here"/u1/u1.use "$here"/u1/limit.use "$here"/u1/Judge.tla "$out/w/"; cd "$out/w"

usecmd() { # <model> <cmd file> [USE home]
  timeout 300 java -Djava.awt.headless=true -jar "${3:-$out/use}/lib/use-gui.jar" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlaops() { # <model> <out dir> [USE home]
  printf 'tlaops model %s\nexit\n' "$out/w/$2" >"gen-$2.cmd"
  usecmd "$1" "gen-$2.cmd" "${3:-}" | grep 'tlaops:' | sed "s|$out/||g" || true
}
tlc() { # <dir> <module> <cfg> <log>
  (cd "$1" && java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}

echo "== 1. USE: every invariant of u1.use holds, and the receiver limit is an explicit error"
printf '!create c1 : C\ncheck -d\nexit\n' >use.cmd
usecmd u1.use use.cmd >use.txt
grep -E 'checked [0-9]+ invariants' use.txt | sed 's/^/  /'
grep -q 'checked 16 invariants.*, 0 failures' use.txt || { cat use.txt; fail "USE does not hold all 16 invariants"; }
printf '?Set{1,2}->powerset()\n?Set{1..16}->powerset()->size()\n?Set{1..17}->powerset()->size()\nexit\n' >limit-use.cmd
usecmd u1.use limit-use.cmd >limit-use.txt
grep -q -- '-> Set{Set{},Set{1},Set{2},Set{1,2}} : Set(Set(Integer))' limit-use.txt || { cat limit-use.txt; fail "USE: powerset of Set{1,2}"; }
grep -q -- '-> 65536 : Integer' limit-use.txt || { cat limit-use.txt; fail "USE: 16 elements"; }
grep -q 'the limit is 16 elements' limit-use.txt || { cat limit-use.txt; fail "USE does not refuse 17 elements"; }
echo "  USE: 16 elements give 65536 subsets, 17 elements are refused with an explicit message"

echo "== 2. the generated spec: no refusal, SUBSET, SANY and TLC accept it, no invariant fails"
tlaops u1.use gen | sed 's/^/  /'
nref=$(grep -cE '	refused' gen/ops.tsv || true); echo "  refused rows in ops.tsv: $nref"
[ "$nref" = 0 ] || fail "the model has refused rows"
grep -q 'SUBSET' gen/UseOps.tla || fail "the spec lacks SUBSET"
(cd gen && java -cp "$tla" tla2sany.SANY UseOps.tla >sany.txt 2>&1) || { tail -20 gen/sany.txt; fail "SANY rejects the spec"; }
grep -qE 'rror' gen/sany.txt && { tail -20 gen/sany.txt; fail "SANY reports an error"; }
tlc gen UseOps UseOps.cfg tlc.txt
grep -q 'No error has been found' gen/tlc.txt || { tail -20 gen/tlc.txt; fail "TLC finds an error in the generated spec"; }
grep -E 'distinct states found|No error' gen/tlc.txt | sed 's/^/  /'

echo "== 3. the judge: Judge.tla states the same values; TLC accepts it, and rejects a wrong value"
printf 'SPECIFICATION Spec\n' >Judge.cfg
java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -deadlock -metadir st-judge -config Judge.cfg Judge </dev/null >judge.txt 2>&1 || true
grep -q 'No error has been found' judge.txt || { tail -20 judge.txt; fail "TLC rejects Judge.tla"; }
echo "  Judge.tla: $(grep -c '^ASSUME' Judge.tla) assumptions hold"
sed 's/^ASSUME Cardinality(SUBSET {1, 2, 3}) = 8/ASSUME Cardinality(SUBSET {1, 2, 3}) = 7/; s/MODULE Judge/MODULE JudgeBad/' Judge.tla >JudgeBad.tla
java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -deadlock -metadir st-jb -config Judge.cfg JudgeBad </dev/null >judge-bad.txt 2>&1 || true
grep -q 'No error has been found' judge-bad.txt && fail "the judge accepts a wrong value"
echo "  a wrong expected value fails the judge"

echo "== 4. the limit: TLC stops with an Assert on the receiver USE refuses"
tlaops limit.use limit | sed 's/^/  /'
tlc limit UseOps UseOps.cfg tlc.txt
grep -q 'powerset() of a set with more than 16 elements' limit/tlc.txt || { tail -20 limit/tlc.txt; fail "TLC does not stop on a receiver of 17 elements"; }
grep -q 'No error has been found' limit/tlc.txt && fail "TLC gives a verdict on a receiver of 17 elements"
echo "  TLC: Assert error on the 17-element receiver, no verdict"

echo "== 5. the broken variant: SUBSET s \\ {{}} fails"
tlaops u1.use mut "$out/mut-use" | sed 's/^/  /'
tlc mut UseOps UseOps.cfg tlc.txt
grep -qE 'Invariant .* is violated' mut/tlc.txt || { tail -20 mut/tlc.txt; fail "the mutant is not caught"; }
grep -E 'Invariant .* is violated' mut/tlc.txt | head -3 | sed 's/^/  /'
echo "== U1 verdicts: all present"
