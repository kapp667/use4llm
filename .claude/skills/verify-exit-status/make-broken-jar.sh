#!/usr/bin/env bash
# Builds a broken variant of use-gui.jar, to show that the exit status check can fail.
# Usage: make-broken-jar.sh <jar> <out jar>
# The broken `Log` keeps the last status reported instead of the largest: `fLargestStatus = status` replaces
# `fLargestStatus = Math.max(fLargestStatus, status)`. The checkout stays unchanged: the patched class is compiled
# in a scratch folder and replaces the class in a copy of the jar.
set -euo pipefail
if [ "$#" -ne 2 ]; then
	echo "usage: make-broken-jar.sh <jar> <out jar>" >&2
	exit 2
fi
jar=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
out=$(mkdir -p "$(dirname "$2")" && cd "$(dirname "$2")" && pwd)/$(basename "$2")
repo=$(cd "$(dirname "$0")/../../.." && pwd)
src=$repo/use-core/src/main/java/org/tzi/use/util/Log.java
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch/src" "$scratch/classes"
sed 's/fLargestStatus = Math.max(fLargestStatus, status);/fLargestStatus = status;/' "$src" >"$scratch/src/Log.java"
if cmp -s "$src" "$scratch/src/Log.java"; then
	echo "the line to break is gone from Log.java: update this script" >&2
	exit 1
fi
javac -nowarn -proc:none -cp "$jar" -d "$scratch/classes" "$scratch/src/Log.java"
cp "$jar" "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar: $out"
