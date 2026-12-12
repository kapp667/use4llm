#!/usr/bin/env bash
# Phase D, unit D2: rerun criteria 3, 4 and 5 for the Split stage from scratch.
# Usage: analysis/phase-d/run-d2.sh <out dir>
# USE_FORK: a checkout of the USE fork with the label statement; USE_RELEASE: an unpacked USE 7.5.0
# release, whose USE jars are replaced by the fork's; TLA2TOOLS: tla2tools.jar.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"; pb="$here/../phase-b"
out="${1:?out dir}"; fork="${USE_FORK:?set USE_FORK}"; rel="${USE_RELEASE:?set USE_RELEASE}"; tla="${TLA2TOOLS:?set TLA2TOOLS}"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"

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
cp "$here"/*.use "$here"/*.settings "$here/rename.tsv" "$pb/birth-target.use" "$pb/target.settings" "$out/"
cd "$out"

usecmd() { timeout 120 java -Djava.awt.headless=true -jar use/lib/use-gui.jar -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true; }
tlaops() { # <model> <settings> <out dir>
  printf 'tlaops %s %s\nexit\n' "$out/$2" "$out/$3" >"gen-$3.cmd"
  usecmd "$1" "gen-$3.cmd" | grep 'tlaops:' | sed "s|$out/||g"
}
tlc() { # <dir> <cfg> [-dump file]
  (cd "$1" && java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$2" -config "$2.cfg" "${@:3}" UseOps </dev/null >"tlc-$2.txt" 2>&1 || true)
  grep -hE 'is violated|distinct states found|depth of the complete|No error has been found' "$1/tlc-$2.txt"
}
trace_states() { grep -cE '^State [0-9]+:' "$1/tlc-UseOps.txt" || true; }

echo "== 3. tlaops on the labelled birth"
tlaops birth-labelled.use birth-labelled.settings gen
seg=gen/birth-labelled.segments.use
echo "-- diff of birth-target.use, renamed by rename.tsv, against $seg (comment lines dropped)"
python3 -I - birth-target.use rename.tsv "$seg" <<'PY' || true
import re, sys, difflib
target, table, gen = sys.argv[1:4]
ren = dict(l.rstrip('\n').split('\t') for l in open(table) if l.strip() and not l.startswith('#'))
def lines(path, renames):
    out = []
    for l in open(path).read().splitlines():
        if l.lstrip().startswith('--'): continue
        parts = re.split(r"('[^']*')", l)  # leave string literals alone
        out.append(''.join(p if p.startswith("'") else re.sub(r'\b\w+\b', lambda m: renames.get(m.group(0), m.group(0)), p) for p in parts))
    return out
a, b = lines(target, ren), lines(gen, {})
d = list(difflib.unified_diff(a, b, 'birth-target.use (renamed)', gen, lineterm='', n=1))
print('\n'.join(d) if d else 'equal')
changed = sum(1 for l in d if l[:1] in '+-' and not l.startswith(('+++', '---')))
print('lines that differ: %d' % changed)
sys.exit(1 if d else 0)
PY
grep -v '^INVARIANT' gen/UseOps.cfg >gen/Full.cfg
echo "-- TLC, invariant"; tlc gen UseOps; echo "trace states: $(trace_states gen)"
echo "-- TLC, full graph"; tlc gen Full

echo "-- control: phase B's hand-written birth-target.use under target.settings, same build"
tlaops birth-target.use target.settings control
grep -v '^INVARIANT' control/UseOps.cfg >control/Full.cfg
tlc control UseOps; echo "trace states: $(trace_states control)"; tlc control Full

echo "== 4. replay of the counterexample in USE, on the generated segment model"
python3 -I "$tr/scripts/replay.py" commands gen/tlc-UseOps.txt "$out/gen" "$out/gen/dump.tsv" >gen/replay.cmd
usecmd "$seg" gen/replay.cmd >gen/replay.txt
python3 -I "$tr/scripts/replay.py" header
python3 -I "$tr/scripts/replay.py" compare gen/tlc-UseOps.txt "$out/gen" "$out/gen/dump.tsv" gen/replay.txt gen/UseOps.cfg gen

echo "== 5a. the same model and settings without 'label write:'"
grep -v 'label write:' birth-labelled.use >birth-nolabel.use
echo "lines removed: $(( $(wc -l <birth-labelled.use) - $(wc -l <birth-nolabel.use) ))"
tlaops birth-nolabel.use birth-labelled.settings nolabel
grep -v '^INVARIANT' nolabel/UseOps.cfg >nolabel/Full.cfg
echo "-- TLC, invariant"; tlc nolabel UseOps
echo "-- TLC, full graph"; tlc nolabel Full

echo "== 5b. an operation with no label is copied byte for byte"
tlaops copy.use copy.settings copy
python3 -I - copy.use copy/copy.segments.use <<'PY'
import sys
src, gen = (open(p).read() for p in sys.argv[1:3])
part = src[src.index('-- copy from here'):src.index('-- copy to here') + len('-- copy to here\n')]
print('unlabelled operation, %d bytes, found verbatim in the segment model: %s' % (len(part), part in gen))
PY

echo "== 5c. two runs give identical output"
tlaops birth-labelled.use birth-labelled.settings gen2
for f in birth-labelled.segments.use birth-labelled.segments.settings UseOps.tla UseOps.cfg ops.tsv types.tsv; do
  cmp -s "gen/$f" "gen2/$f" && echo "identical: $f" || echo "DIFFERENT: $f"
done

echo "== refusals: the bodies of unit D3"
tlaops refuse-while.use refuse-while.settings refuse-while
tlaops refuse-if.use refuse-if.settings refuse-if
