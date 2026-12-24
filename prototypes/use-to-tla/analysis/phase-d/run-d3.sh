#!/usr/bin/env bash
# Phase D, unit D3: rerun the checks of the Split stage on loops, ifs, @pre and reuse from scratch.
# Usage: analysis/phase-d/run-d3.sh <out dir>
# USE_FORK, USE_RELEASE and TLA2TOOLS as for run-d2.sh. Check 4 runs run-d2.sh into <out dir>/d2.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; tla="${TLA2TOOLS:?set TLA2TOOLS}"; : "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"

echo "== 4. run-d2.sh, unchanged; it also builds the fork, the USE home and the translator used below"
"$here/run-d2.sh" "$out/d2" >"$out/d2.txt" 2>&1 && echo "run-d2.sh exit 0" || echo "run-d2.sh FAILED"
grep -E 'lines that differ|is violated|distinct states found|trace states|^gen|found verbatim|identical|DIFFERENT|tlaops:' "$out/d2.txt" | sed "s|$out/d2/||g"
cp "$here"/incby.* "$here"/bump.* "$here"/bump-*.settings "$out/"
cd "$out"

usecmd() { timeout 120 java -Djava.awt.headless=true -jar d2/use/lib/use-gui.jar -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true; }
tlaops() { # <model> <settings> <out dir>
  printf 'tlaops %s %s\nexit\n' "$out/$2" "$out/$3" >"gen-$3.cmd"
  usecmd "$1" "gen-$3.cmd" | grep 'tlaops:' | sed "s|$out/||g"
}
tlc() { # <dir>
  (cd "$1" && java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir st -config UseOps.cfg UseOps </dev/null >tlc-UseOps.txt 2>&1 || true)
  grep -hE 'is violated|distinct states found|depth of the complete|No error has been found' "$1/tlc-UseOps.txt"
  echo "trace states: $(grep -cE '^State [0-9]+:' "$1/tlc-UseOps.txt" || true)"
}
steps() { # the trace's steps: record, operation, arguments, the record's pc after the step
  python3 -I - "$1/tlc-UseOps.txt" <<'PY'
import re, sys
for block in open(sys.argv[1]).read().split('\nState ')[1:]:
    n = block.split(':')[0]
    m = re.search(r'last = \[self \|-> (\S+), step \|-> "([^"]+)", op \|-> "([^"]*)", args \|-> <<([^>]*)>>', block)
    st = block[block.index('/\\ st = '):]
    pc = re.search(r'Call::pc" :> \(([^)]*)\)', st)
    print('  state %s: %s' % (n, '%s %s %s(%s), pc %s' % (m.group(2), m.group(1), m.group(3), m.group(4), pc.group(1) if pc else '-') if m else 'initial'))
PY
}
replay() { # <model> <dir>
  python3 -I "$tr/scripts/replay.py" commands "$2/tlc-UseOps.txt" "$out/$2" "$out/$2/dump.tsv" >"$2/replay.cmd"
  usecmd "$2/$1" "$2/replay.cmd" >"$2/replay.txt"
  python3 -I "$tr/scripts/replay.py" compare "$2/tlc-UseOps.txt" "$out/$2" "$out/$2/dump.tsv" "$2/replay.txt" "$2/UseOps.cfg" "$2"
}

echo "== 1. incBy: two locals and a loop across a split, calls Register::incBy 2, k in {1, 2}"
tlaops incby.use incby.settings incby
tlc incby; steps incby
python3 -I "$tr/scripts/replay.py" header
replay incby.segments.use incby

echo "== 2. bump: a label inside an if, calls Register::bump 2"
tlaops bump.use bump.settings bump
tlc bump; steps bump
replay bump.segments.use bump

echo "== 3. reuse: calls Register::bump 1 reuse, and the control calls Register::bump 1"
tlaops bump.use bump-reuse.settings reuse
tlc reuse; steps reuse
replay bump.segments.use reuse
tlaops bump.use bump-once.settings once
tlc once
