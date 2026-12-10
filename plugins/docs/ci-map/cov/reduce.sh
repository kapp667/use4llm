#!/usr/bin/env bash
# Reduce the traces that run.sh wrote to <out>/<job>.lines, one "+ path:line " per executed line,
# and delete the raw traces. merge.py reads the .lines files and <out>/py/.coverage.
# Usage: reduce.sh <out dir>
set -eu
out="$1"
for t in "$out"/*.xtrace; do
	j="$(basename "$t" .xtrace)"
	sed -nE 's/^\++ ([^ ]+:[0-9]+) .*/+ \1 /p' "$t" | sort -u >"$out/$j.lines"
	echo "$j: $(wc -l <"$out/$j.lines") distinct lines from $(du -h "$t" | cut -f1) of trace"
	rm "$t"
done
python3 -m coverage combine --keep --data-file="$out/py/.coverage" "$out/py"
