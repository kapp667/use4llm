#!/usr/bin/env bash
# Builds a broken variant of the plugin jar, to show that the labels check can fail.
# Usage: make-broken-jar.sh <USE home> <plugin jar> <out jar>
# The variant parks a call at every await, also when the condition holds: the lowering emits `Goto(await_k)`
# without the `If` that tests the condition first. The checkout stays unchanged: the patched class is compiled in a
# scratch folder and replaces the class in a copy of the jar.
set -euo pipefail
if [ "$#" -ne 3 ]; then
	echo "usage: make-broken-jar.sh <USE home> <plugin jar> <out jar>" >&2
	exit 2
fi
use_home=$(cd "$1" && pwd)
jar=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
out=$(mkdir -p "$(dirname "$3")" && cd "$(dirname "$3")" && pwd)/$(basename "$3")
repo=$(cd "$(dirname "$0")/../../.." && pwd)
rel=read/BodyLowering.java
src=$repo/plugins/TlaPlugin/src/main/java/org/tzi/use/tla/$rel
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch/src/$(dirname "$rel")" "$scratch/classes"
patched=$scratch/src/$rel
sed 's|out.add(new Ir.If(cond.get(), rest, List.of(new Ir.Goto(new Ir.LabelRef(label)))));|out.add(new Ir.Goto(new Ir.LabelRef(label)));|' "$src" >"$patched"
if cmp -s "$src" "$patched"; then
	echo "the line to break is gone from $rel: update this script" >&2
	exit 1
fi
cls="$jar:$(find "$use_home"/lib -maxdepth 1 -name "*.jar" | tr "\n" ":")"
javac -nowarn -proc:none -cp "$cls" -d "$scratch/classes" "$patched"
cp "$jar" "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar: $out"
