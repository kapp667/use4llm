#!/usr/bin/env bash
# Phase D, unit D4a: an invariant marked @tla(at="quiescent") is checked only when no call is open.
# Usage: analysis/phase-d/run-d4a.sh <out dir>
# USE_FORK, USE_RELEASE and TLA2TOOLS as for run-d2.sh. Check 5 runs run-d3.sh into <out dir>/d3,
# which also builds the fork, the USE home and the translator used below.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
out="${1:?out dir}"; tla="${TLA2TOOLS:?set TLA2TOOLS}"; : "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"

echo "== 5. run-d3.sh, unchanged; it runs run-d2.sh and builds what the checks below use"
"$here/run-d3.sh" "$out/d3" >"$out/d3.txt" 2>&1 && echo "run-d3.sh exit 0" || { echo "run-d3.sh FAILED"; exit 1; }
grep -E 'lines that differ|is violated|distinct states found|trace states|found verbatim|identical|DIFFERENT|tlaops:|exit 0|FAILED' "$out/d3.txt" | sed "s|$out/d3/||g"
cd "$out"
cp "$here"/transfer.* .
grep -v '@tla(at="quiescent")' transfer.use >plain.use
sed 's/self.b := self.b + k$/self.b := self.b/' transfer.use >lost.use
if cmp -s transfer.use lost.use || cmp -s transfer.use plain.use; then echo "a variant equals the probe"; exit 1; fi

usecmd() { timeout 120 java -Djava.awt.headless=true -jar d3/d2/use/lib/use-gui.jar -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true; }
run() { # <model> <out dir>: tlaops, then TLC, then the trace's last state
  printf 'tlaops %s %s\nexit\n' "$out/transfer.settings" "$out/$2" >"gen-$2.cmd"
  usecmd "$1" "gen-$2.cmd" | grep 'tlaops:' | sed "s|$out/||g"
  grep -E '^Inv_Bank_total ==|^Quiescent ==' "$2/UseOps.tla" || true
  (cd "$2" && java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir st -config UseOps.cfg UseOps </dev/null >tlc-UseOps.txt 2>&1 || true)
  grep -hE 'is violated|distinct states found|No error has been found' "$2/tlc-UseOps.txt"
  echo "trace states: $(grep -cE '^State [0-9]+:' "$2/tlc-UseOps.txt" || true)"
  python3 -I - "$2/tlc-UseOps.txt" <<'PY'
import re, sys
blocks = open(sys.argv[1]).read().split('\nState ')[1:]
if blocks:
    b = blocks[-1]; b = b[b.index('/\\ st = '):]
    pc = re.search(r'BankMoveCall::pc" :> \(([^)]*)\)', b)
    a = re.search(r'Bank::a" :> \(([^)]*)\)', b); bb = re.search(r'Bank::b" :> \(([^)]*)\)', b)
    pcs = re.findall(r':> ("[^"]*"|Undef)', pc.group(1)) if pc else []
    print('  last state: a %s, b %s, call records pc %s, %s' % (a.group(1), bb.group(1), ', '.join(pcs),
          'a call is open' if any(p not in ('Undef', '"done"') for p in pcs) else 'no call is open'))
PY
}

echo "== 1. without the annotation: the invariant is checked in every state"
run plain.use plain | tee plain.txt

echo "== 2. with @tla(at=\"quiescent\"): checked only when no call is open"
run transfer.use quiescent | tee quiescent.txt

echo "== 3. control: the call ends with the total still broken, with the annotation"
run lost.use lost | tee lost.txt

echo "== 4. the fork's USE accepts the annotated model"
printf 'check\nexit\n' >check.cmd
usecmd transfer.use check.cmd | tee check.txt
if grep -qiE 'error|unexpected|expecting' check.txt; then echo "the fork refused the annotation"; exit 1; fi
echo "no error from the fork's USE"

echo "== verdicts"
want() { grep -q "$2" "$1.txt" && echo "$1: $2" || { echo "$1: missing '$2'"; exit 1; }; }
want plain 'Inv_Bank_total is violated'; want plain 'a call is open'
want quiescent 'No error has been found'
want lost 'Inv_Bank_total is violated'; want lost 'no call is open'
