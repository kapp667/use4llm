#!/usr/bin/env bash
# Phase F, unit F1: Split keeps the meaning of one call, over generated labelled bodies.
# Usage: analysis/phase-f/split-check.sh <out dir> [seeds]   (default 30 seeds)
# USE_FORK, USE_RELEASE and TLA2TOOLS as for analysis/phase-d/run-d2.sh (TLA2TOOLS is not used).
# Exits 0 when every seed agrees or is refused for a reason that analysis/phase-d.md lists, and
# the control (a Split that drops the last plain statement of each sequence) gives a differ.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; seeds="${2:-30}"; fork="${USE_FORK:?set USE_FORK}"; rel="${USE_RELEASE:?set USE_RELEASE}"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"

home() { # <dir> <translator dir>: a USE home with the fork's jars and that translator's plugin
  cp -r "$rel" "$1"
  cp "$fork/use-core/target/use-core-7.5.0.jar" "$1/lib/"
  cp "$fork/use-gui/target/use-gui.jar" "$1/lib/use-gui.jar"
  rm -f "$1/lib/plugins"/ModelValidatorPlugin*.jar "$1/lib/plugins"/use2tla*.jar
  "$2/build.sh" "$1" >"$1.build.txt" 2>&1
  cp "$2/build/use2tla.jar" "$1/lib/plugins/"
}
counts() { cut -f4 "$1" | tail -n +2 | sort | uniq -c | tr '\n' ' '; echo; }

echo "== 0. build the fork, a USE home with its jars and the translator, and one with a broken Split"
if [ ! -f "$fork/use-core/target/use-core-7.5.0.jar" ] || [ ! -f "$fork/use-gui/target/use-gui.jar" ]; then
  (cd "$fork" && { mvn -q -B -o -pl use-core,use-gui -am package -DskipTests || mvn -q -B -pl use-core,use-gui -am package -DskipTests; } >"$out/mvn.txt" 2>&1)
fi
mkdir -p "$out/broken-tr"
cp -r "$tr/plugin" "$tr/build.sh" "$out/broken-tr/"
python3 -I - "$out/broken-tr/plugin/src/org/tzi/use/plugin/tla/Split.java" <<'PY'
import sys
p = sys.argv[1]; s = open(p).read()
old = "List<Code> out = new ArrayList<>(List.of(new Text(h.from(), h.to())));"
assert s.count(old) == 1, "the patch point of the control is gone"
open(p, "w").write(s.replace(old, "List<Code> out = new ArrayList<>(rest.isEmpty() ? List.<Code>of() : List.<Code>of(new Text(h.from(), h.to())));"))
PY
home "$out/use" "$tr"
home "$out/use-broken" "$out/broken-tr"

echo "== 1. $seeds seeds, the Split of this checkout"
python3 -I "$here/split_check.py" "$out/use" "$out/seeds" "$seeds" >"$out/split-check.tsv"
cat "$out/split-check.tsv"
echo "counts: $(counts "$out/split-check.tsv")"

echo "== 2. control: the same seeds, a Split that drops the last plain statement of each sequence"
python3 -I "$here/split_check.py" "$out/use-broken" "$out/control" "$seeds" >"$out/control.tsv"
grep -P '\tdiffer\t' "$out/control.tsv" | head -5 || true
echo "counts: $(counts "$out/control.tsv")"

# The refusals that analysis/phase-d.md lists under "What Split still refuses".
listed='a label inside a for|must carry a label|reads @pre|is not a property chain|assigns the parameter|is bound again|is used twice among'
bad=$(tail -n +2 "$out/split-check.tsv" | grep -vP '\tagree\t' | grep -cvP "\trefused\t.*($listed)" || true)
caught=$(tail -n +2 "$out/control.tsv" | cut -f4 | grep -c '^differ$' || true)
echo "seeds that neither agree nor are refused for a listed reason: $bad; control seeds that differ: $caught"
[ "$bad" -eq 0 ] && [ "$caught" -gt 0 ]
