#!/usr/bin/env bash
# Issue kapp667/use4llm-plugins#193: a body that starts with a label can jump back to it. Split gave
# that label's segment only the entry step (new-call), so a jump back to it had no enabled action
# and the spec stopped in silence. The body of i193/entry.use opens with a labelled while, whose
# turns jump back to its label, and ends with a goto back to the same label. USE, the generated
# spec and the hand-written PlusCal judge i193/Judge.tla must reach the same states of (n, k) and
# end the call at n = k = 4, and the only deadlock of the generated spec must be after the call
# ends. A mutant translator with the old behaviour, patched in a copy of the source in the out
# dir, must fail the comparison.
# Usage: analysis/phase-s/run-193.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"; inv="$here/../tla-inventory"
out="${1:?out dir}"; fork="${USE_FORK:?set USE_FORK}"; rel="${USE_RELEASE:?set USE_RELEASE}"; tla="${TLA2TOOLS:?set TLA2TOOLS}"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }
proj() { python3 -I "$here/i193/project.py" "$@"; }

echo "== 0. build the fork's USE home with the translator, and with a mutant of it"
[ -f "$fork/bazel-bin/use-assembly/use_home/lib/use-core-7.5.0.jar" ] && [ -f "$fork/bazel-bin/use-assembly/use_home/lib/use-gui.jar" ] || fail "the fork is not built: run analysis/tla-inventory/probe.sh first"
use="$out/use"; cp -r "$rel" "$use"
cp "$fork/bazel-bin/use-assembly/use_home/lib/use-core-7.5.0.jar" "$use/lib/"; cp "$fork/bazel-bin/use-assembly/use_home/lib/use-gui.jar" "$use/lib/use-gui.jar"
rm -f "$use/lib/plugins"/ModelValidatorPlugin*.jar "$use/lib/plugins"/use2tla*.jar
cp -r "$use" "$out/mut-use"
"$tr/build.sh" "$use" >"$out/build.txt" 2>&1 || { tail -20 "$out/build.txt"; fail "translator build"; }
cp "$tr/build/use2tla.jar" "$use/lib/plugins/"
# The mutant: the old behaviour, in which the label that starts the body is only the entry step.
mkdir "$out/mut-tr"; cp -r "$tr/plugin" "$tr/build.sh" "$out/mut-tr/"
python3 -I - "$out/mut-tr/plugin/src/org/tzi/use/plugin/tla/Split.java" <<'PY'
import sys
p = sys.argv[1]; s = open(p).read()
old = "boolean reentered = !entry.equals(ENTRY)"
if s.count(old) != 1: sys.exit("the mutant does not apply")
open(p, "w").write(s.replace(old, "boolean reentered = false && !entry.equals(ENTRY)"))
PY
"$out/mut-tr/build.sh" "$out/mut-use" >"$out/mut-build.txt" 2>&1 || { tail -20 "$out/mut-build.txt"; fail "mutant build"; }
cp "$out/mut-tr/build/use2tla.jar" "$out/mut-use/lib/plugins/"

usecmd() { # <model> <cmd file> <USE home>
  timeout 300 java -Djava.awt.headless=true -jar "${3:-$use}/lib/use-gui.jar" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlc() { # <dir> <module> <cfg> <log>: TLC with the state graph dumped to <dir>/graph.dump
  (cd "$1" && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -dump graph -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}
gen() { # <dir> <USE home> <model>: tlaops, then TLC as generated and with deadlock checking on
  printf 'tlaops model %s\nexit\n' "$1" >"$1.cmd"
  (cd "$(dirname "$1")" && usecmd "$3" "$1.cmd" "$2") | grep 'tlaops:' | sed "s|$out/||g" >"$1-msg.txt" || true
  [ -f "$1/UseOps.tla" ] || { cat "$1-msg.txt"; fail "tlaops wrote no spec in $1"; }
  tlc "$1" UseOps UseOps.cfg tlc.txt
  sed 's/^CHECK_DEADLOCK FALSE$/CHECK_DEADLOCK TRUE/' "$1/UseOps.cfg" >"$1/Deadlock.cfg"
  grep -q '^CHECK_DEADLOCK TRUE$' "$1/Deadlock.cfg" || fail "the generated cfg turns deadlock checking off another way"
  (cd "$1" && timeout 300 java -cp "$tla" tlc2.TLC -workers 1 -metadir st-dl -config Deadlock.cfg UseOps </dev/null >deadlock.txt 2>&1 || true)
}

echo "== 1. the probe soil.use: op_while_labelled, whose body opens with label lw: while, gets a step for a jump back to lw"
p="$out/probe"; mkdir -p "$p"; cp "$inv/probes/soil.use" "$p/"
gen "$p/gen" "$use" soil.use
grep -q '^step call COp_while_labelledCall::op_while_labelled_lw$' "$p/gen/soil.segments.settings" || fail "the probe's settings have no call step for lw"
grep -q '^Step_call_COp_while_labelledCall_op_while_labelled_lw(' "$p/gen/UseOps.tla" || fail "the probe's spec has no Step_call_..._lw"
grep -q 'No error has been found' "$p/gen/tlc.txt" || { tail -20 "$p/gen/tlc.txt"; fail "SANY or TLC on the probe"; }
echo "  probe: $(cat "$p/gen-msg.txt"); Step_call_COp_while_labelledCall_op_while_labelled_lw in Next; TLC: no error"

echo "== 2. USE, the generated spec and the judge reach the same states of (n, k)"
w="$out/w"; mkdir -p "$w"; cp "$here/i193/entry.use" "$w/"
printf '!create c : Counter\n!c.count()\n?c.n\n?c.k\nexit\n' >"$w/use.cmd"
(cd "$w" && usecmd entry.use use.cmd) >"$w/use.txt"
uv="$(grep -o -- '-> [0-9]* : Integer' "$w/use.txt" | awk '{print $2}' | paste -sd,)"
[ "$uv" = "4,4" ] || { cat "$w/use.txt"; fail "USE: (n, k) after count() is ($uv), not (4,4)"; }
gen "$w/gen" "$use" entry.use
grep -q ' 0 refused' "$w/gen-msg.txt" || { cat "$w/gen-msg.txt"; fail "the model has refused rows"; }
grep -q 'No error has been found' "$w/gen/tlc.txt" || { tail -20 "$w/gen/tlc.txt"; fail "TLC reports an error on the generated spec"; }
j="$w/judge"; mkdir -p "$j"; cp "$here/i193/Judge.tla" "$here/i193/Judge.cfg" "$j/"
(cd "$j" && java -cp "$tla" pcal.trans -nocfg Judge.tla >pcal.txt 2>&1) || { cat "$j/pcal.txt"; fail "pcal.trans"; }
tlc "$j" Judge Judge.cfg tlc.txt
grep -q 'No error has been found' "$j/tlc.txt" || { tail -20 "$j/tlc.txt"; fail "TLC reports an error or a deadlock on the judge"; }
gs="$(proj states "$w/gen/graph.dump")"; js="$(proj states "$j/graph.dump")"
gf="$(proj final "$w/gen/graph.dump")"; jf="$(proj final "$j/graph.dump")"
[ "$js" = "0,2 1,2 2,2 2,4 3,4 4,4" ] || fail "the judge reaches {$js}"
[ "$gs" = "$js" ] || fail "the generated spec reaches {$gs}, the judge {$js}"
[ "$gf" = "$uv" ] && [ "$jf" = "$uv" ] || fail "the call ends at ($gf) in the generated spec, ($jf) in the judge, ($uv) in USE"
echo "  USE: (n, k) = ($uv) after count(). generated spec and judge: TLC finds no error, both reach {$gs}, and the call ends at ($gf) in both"

echo "== 3. deadlock checking on: the generated spec deadlocks only after the call ends"
grep -q 'Deadlock reached' "$w/gen/deadlock.txt" || { tail -20 "$w/gen/deadlock.txt"; fail "TLC with deadlock checking on reports no deadlock on the generated spec, whose one call ends"; }
ge="$(proj end "$w/gen/deadlock.txt")"
[ "$ge" = "4,4 done" ] || fail "the generated spec deadlocks at ($ge), before the call ends"
echo "  generated spec: the first deadlock TLC finds is at (n, k) = ($ge); the judge has no deadlock"

echo "== 4. the broken variant: the old Split, in which the label that starts the body has no call step"
gen "$w/gen-mut" "$out/mut-use" entry.use
grep -q ' 0 refused' "$w/gen-mut-msg.txt" || { cat "$w/gen-mut-msg.txt"; fail "the mutant refuses the model"; }
grep -q '^Step_call_CounterCountCall_count_Top(' "$w/gen-mut/UseOps.tla" && fail "the mutant has a call step for Top"
ms="$(proj states "$w/gen-mut/graph.dump")"; me="$(proj end "$w/gen-mut/deadlock.txt")"
[ "$ms" != "$js" ] || fail "the mutant reaches the judge's states {$ms}"
grep -q 'No error has been found' "$w/gen-mut/tlc.txt" || fail "TLC as generated reports an error on the mutant: the old bug was not silent"
[ "$me" != "4,4 done" ] || fail "the mutant deadlocks only after the call ends"
echo "  mutant: TLC as generated finds no error, yet it reaches {$ms}, the judge {$js}; with deadlock checking on it stops at ($me). The comparison fails"
echo "193 OK"
