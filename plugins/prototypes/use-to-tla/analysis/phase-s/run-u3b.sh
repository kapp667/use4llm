#!/usr/bin/env bash
# Phase S, unit U3b: the SOIL statement goto L, written by Split as PlusCal's goto: the segment that
# holds it sets pc to L and ends its step. The counter u3b/goto.use loops back with goto Loop until
# n is 3 and jumps forward with goto Fin over n := 9. USE, the generated spec and the hand-written
# PlusCal judge u3b/Judge.tla must reach the same values of n, and an invariant the loop breaks must
# fail in the generated spec and in the judge on the same trace of n. A mutant translator, patched
# in a copy of the source in the out dir, that writes each goto as a no-op must reach other values.
# Usage: analysis/phase-s/run-u3b.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"; inv="$here/../tla-inventory"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
tla="$TLA2TOOLS"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }
proj() { python3 -I "$here/u3b/project.py" "$@"; }

echo "== 1. the probe: tlaops, SANY, TLC (probe.sh builds the USE home and the translator, and checks every inventory row)"
"$inv/probe.sh" "$out/probe" >"$out/probe.txt" 2>&1 || { tail -20 "$out/probe.txt"; fail "probe.sh"; }
use="$out/probe/use"
grep -q ' 0 refused' "$out/probe/work/goto/msg.txt" || fail "the goto probe has refusals"
grep -q 'No error has been found' "$out/probe/gen/goto/tlc.txt" || fail "TLC on the generated goto probe"
[ "$(grep -c "self.pc := 'Loop'" "$out/probe/gen/goto/goto.segments.use")" = 2 ] || fail "the segment model holds no goto Loop"
echo "  goto probe: $(sed "s|$out/||g" "$out/probe/work/goto/msg.txt" | head -1); TLC: no error"

# The mutant: a copy of the translator source in which goto L goes on to the next statement.
mkdir "$out/mut-tr"; cp -r "$tr/plugin" "$tr/build.sh" "$out/mut-tr/"
python3 -I - "$out/mut-tr/plugin/src/org/tzi/use/plugin/tla/Split.java" <<'PY'
import sys
p = sys.argv[1]; s = open(p).read()
old = "if (h instanceof Goto g) {\n"
if s.count(old) != 1: sys.exit("the mutant does not apply")
open(p, "w").write(s.replace(old, old + "\t\t\tif (true) return segments(rest, k, segs, c, op); // mutant: the goto is a no-op\n"))
PY
cp -r "$use" "$out/mut-use"; rm -f "$out/mut-use/lib/plugins"/use2tla*.jar
"$out/mut-tr/build.sh" "$out/mut-use" >"$out/mut-build.txt" 2>&1
cp "$out/mut-tr/build/use2tla.jar" "$out/mut-use/lib/plugins/"

usecmd() { # <model> <cmd file> <USE home>
  timeout 300 java -Djava.awt.headless=true -jar "${3:-$use}/lib/use-gui.jar" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlc() { # <dir> <module> <cfg> <log>: TLC with the state graph dumped to <dir>/graph.dump
  (cd "$1" && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -dump graph -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}
# One case: <name> <limit>. USE's run, then tlaops and TLC with the translator and with the mutant, then the judge.
case_dir() {
  local d="$out/w/$1"; mkdir -p "$d"; sed "s/LIMIT/$2/" "$here/u3b/goto.use" >"$d/goto.use"
  printf '!create c : Counter\n!c.count()\n?c.n\ncheck\nexit\n' >"$d/use.cmd"
  (cd "$d" && usecmd goto.use use.cmd) >"$d/use.txt"
  for h in "" mut; do
    local g="gen${h:+-$h}"
    printf 'tlaops model %s\nexit\n' "$d/$g" >"$d/$g.cmd"
    (cd "$d" && usecmd goto.use "$g.cmd" "${h:+$out/mut-use}") | grep 'tlaops:' | sed "s|$out/||g" >"$d/$g-msg.txt" || true
    tlc "$d/$g" UseOps UseOps.cfg tlc.txt
  done
  local j="$d/judge"; mkdir -p "$j"; sed "s/LIMIT/$2/" "$here/u3b/Judge.tla" >"$j/Judge.tla"; cp "$here/u3b/Judge.cfg" "$j/"
  (cd "$j" && java -cp "$tla" pcal.trans -nocfg Judge.tla >pcal.txt 2>&1) || { cat "$j/pcal.txt"; fail "pcal.trans"; }
  tlc "$j" Judge Judge.cfg tlc.txt
}
case_dir hold 4; case_dir bad 3

echo "== 2. the invariant holds (bound 4): USE, the generated spec and the judge reach the same values of n"
w="$out/w/hold"
grep -q ' 0 refused' "$w/gen-msg.txt" || { cat "$w/gen-msg.txt"; fail "the model has refused rows"; }
grep -q -- '-> 3 : Integer' "$w/use.txt" || { cat "$w/use.txt"; fail "USE: n is not 3 after count()"; }
grep -q 'FAILED' "$w/use.txt" && { cat "$w/use.txt"; fail "USE: an invariant fails"; }
grep -q 'No error has been found' "$w/gen/tlc.txt" || { tail -20 "$w/gen/tlc.txt"; fail "TLC reports an error on the generated spec"; }
grep -q 'No error has been found' "$w/judge/tlc.txt" || { tail -20 "$w/judge/tlc.txt"; fail "TLC reports an error on the judge"; }
gv="$(proj values "$w/gen/graph.dump")"; jv="$(proj values "$w/judge/graph.dump")"
[ "$gv" = "0 1 2 3" ] || fail "the generated spec reaches n in {$gv}, not {0 1 2 3}"
[ "$jv" = "$gv" ] || fail "the judge reaches n in {$jv}, the generated spec in {$gv}"
grep -q '"CounterCountCall::pc" :> (O_CounterCountCall1 :> "done")' "$w/gen/graph.dump" || fail "no generated state ends the call"
echo "  USE: n = 3 after count(), the invariant holds. generated spec and judge: TLC finds no error, n in {$gv} in both graphs"

echo "== 3. the invariant breaks (bound 3): the generated spec and the judge fail on the same trace of n"
w="$out/w/bad"
grep -q 'FAILED' "$w/use.txt" || { cat "$w/use.txt"; fail "USE: check does not report the broken invariant"; }
grep -q 'is violated' "$w/gen/tlc.txt" || { tail -20 "$w/gen/tlc.txt"; fail "TLC finds no violation on the generated spec"; }
grep -q 'Invariant Below is violated' "$w/judge/tlc.txt" || { tail -20 "$w/judge/tlc.txt"; fail "TLC finds no violation on the judge"; }
gt="$(proj trace "$w/gen/tlc.txt")"; jt="$(proj trace "$w/judge/tlc.txt")"
gn="$(grep -c '^State [0-9]*:' "$w/gen/tlc.txt")"; jn="$(grep -c '^State [0-9]*:' "$w/judge/tlc.txt")"
[ "$gt" = "0 1 2 3" ] || fail "the generated trace of n is '$gt', not '0 1 2 3'"
[ "$jt" = "$gt" ] || fail "the judge trace of n is '$jt', the generated one '$gt'"
echo "  USE: check reports the invariant FAILED with n = 3. TLC: violation in the generated spec after $gn states and in the judge after $jn; n runs $gt in both"

echo "== 4. the broken variant: a translator that writes goto as a no-op reaches other values of n"
w="$out/w/hold"
grep -q ' 0 refused' "$w/gen-mut-msg.txt" || { cat "$w/gen-mut-msg.txt"; fail "the mutant refuses the model"; }
mv="$(proj values "$w/gen-mut/graph.dump")"
[ "$mv" != "$(proj values "$w/judge/graph.dump")" ] || fail "the mutant reaches the judge's values of n: {$mv}"
grep -q 'No error has been found' "$w/gen-mut/tlc.txt" && fail "TLC finds no error on the mutant, whose n reaches 9"
echo "  mutant: n in {$mv}, the judge {$(proj values "$w/judge/graph.dump")}; TLC: $(grep -m1 'is violated' "$w/gen-mut/tlc.txt" || echo 'an error'). The comparison fails"
echo "U3b OK"
