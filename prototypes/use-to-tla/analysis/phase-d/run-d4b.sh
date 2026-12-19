#!/usr/bin/env bash
# Phase D, unit D4b: with "refines atomic", tlaops also writes the atomic spec of the model and a
# property Refines, which TLC checks: the split spec implements the atomic one.
# Usage: analysis/phase-d/run-d4b.sh <out dir>
# USE_FORK, USE_RELEASE and TLA2TOOLS as for run-d2.sh. Check 4 runs run-d4a.sh into <out dir>/d4a,
# which runs run-d3.sh and run-d2.sh and builds the fork, the USE home and the translator used below.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
tr="$here/../../translator"
out="${1:?out dir}"; tla="${TLA2TOOLS:?set TLA2TOOLS}"; : "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"

echo "== 4. run-d4a.sh, unchanged; it runs run-d3.sh and run-d2.sh and builds what the checks below use"
"$here/run-d4a.sh" "$out/d4a" >"$out/d4a.txt" 2>&1 && echo "run-d4a.sh exit 0" || { echo "run-d4a.sh FAILED"; exit 1; }
grep -E 'lines that differ|is violated|distinct states found|trace states|found verbatim|identical|DIFFERENT|tlaops:|exit 0|FAILED|last state|^(plain|quiescent|lost):' "$out/d4a.txt" | sed "s|$out/d4a/||g"
cd "$out"
cp "$here"/birth-labelled.use "$here"/birth-fixed.use "$here"/refines.settings .
use=d4a/d3/d2/use

usecmd() { timeout 120 java -Djava.awt.headless=true -jar "$use/lib/use-gui.jar" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true; }
tlaops() { # <model> <out dir>
  printf 'tlaops %s %s\nexit\n' "$out/refines.settings" "$out/$2" >"gen-$2.cmd"
  usecmd "$1" "gen-$2.cmd" | grep 'tlaops:' | sed "s|$out/||g"
}
tlc() { # <dir>: TLC on the cfg tlaops wrote, with its INVARIANT and its PROPERTY Refines
  (cd "$1" && java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir st -config UseOps.cfg UseOps </dev/null >tlc-UseOps.txt 2>&1 || true)
  grep -hE 'is violated|distinct states found|No error has been found' "$1/tlc-UseOps.txt"
  echo "trace states: $(grep -cE '^State [0-9]+:' "$1/tlc-UseOps.txt" || true)"
}

echo "== 1. the racy birth: free is computed in the entry segment and written in write"
tlaops birth-labelled.use racy | tee racy.txt
grep -E '^(PROPERTY|INVARIANT)' racy/UseOps.cfg
tlc racy | tee -a racy.txt
echo "-- replay of the trace in the fork's USE, on the generated segment model"
python3 -I "$tr/scripts/replay.py" commands racy/tlc-UseOps.txt "$out/racy" "$out/racy/dump.tsv" >racy/replay.cmd
grep -E '^!' racy/replay.cmd | sed 's/^/  /'
usecmd racy/birth-labelled.segments.use racy/replay.cmd >racy/replay.txt
python3 -I "$tr/scripts/replay.py" header
python3 -I "$tr/scripts/replay.py" compare racy/tlc-UseOps.txt "$out/racy" "$out/racy/dump.tsv" racy/replay.txt racy/UseOps.cfg racy | tee replay.tsv
echo "-- the last step as one atomic call in the fork's USE, on the model without its label"
grep -v 'label write:' birth-labelled.use >atomic.use
printf '!create O_Person1 : Person\n!O_Person1.birth(%s)\n!O_Person1.birth(%s)\nc\nexit\n' "'Ada'" "'Bob'" >atomic.cmd
usecmd atomic.use atomic.cmd | grep -iE 'precondition|unborn' | tee atomic.txt

echo "== 2. the fixed birth: free is computed inside write"
tlaops birth-fixed.use fixed | tee fixed.txt
tlc fixed | tee -a fixed.txt

echo "== 3. control: the atomic spec of the fixed birth always writes 'Ada'"
cp -r fixed broken; rm -rf broken/st broken/tlc-UseOps.txt
sed -i 's/\(!\.s\.att\["Person::name"\]\[o_[0-9]*\] = \)c_[0-9]*\.v_n\]/\1"Ada"]/' broken/UseOpsAtomic.tla
if cmp -s fixed/UseOpsAtomic.tla broken/UseOpsAtomic.tla; then echo "the control changed nothing"; exit 1; fi
{ diff fixed/UseOpsAtomic.tla broken/UseOpsAtomic.tla || true; } | grep '^>' | sed 's/^> */  /'
tlc broken | tee broken.txt

echo "== verdicts"
want() { grep -q "$2" "$1" && echo "$1: $2" || { echo "$1: missing '$2'"; exit 1; }; }
want racy.txt 'refines UseOpsAtomic'; want racy.txt 'Action property .* of module UseOpsAtomic is violated'
want replay.tsv "$(printf '\tagree\t')"; want atomic.txt 'unborn'
want fixed.txt 'refines UseOpsAtomic'; want fixed.txt 'No error has been found'
want broken.txt 'Action property .* of module UseOpsAtomic is violated'
