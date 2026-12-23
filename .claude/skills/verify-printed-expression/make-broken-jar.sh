#!/usr/bin/env bash
# Builds a broken variant of use-gui.jar, to show that the printed expression check can fail.
# Usage: make-broken-jar.sh <jar> <out jar>
# The broken `ASTExpression` drops the `@pre` of the expression inside a `collect` shorthand: `c.p@pre` reads `p`
# after the call. The checkout stays unchanged: the patched class is compiled in a scratch folder and replaces the
# class in a copy of the jar.
set -euo pipefail
if [ "$#" -ne 2 ]; then
	echo "usage: make-broken-jar.sh <jar> <out jar>" >&2
	exit 2
fi
jar=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
out=$(mkdir -p "$(dirname "$2")" && cd "$(dirname "$2")" && pwd)/$(basename "$2")
repo=$(cd "$(dirname "$0")/../../.." && pwd)
src=$repo/use-core/src/main/java/org/tzi/use/parser/ocl/ASTExpression.java
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch/src" "$scratch/classes"
sed '/if (isPre()) expr\.setIsPre();/d' "$src" >"$scratch/src/ASTExpression.java"
if cmp -s "$src" "$scratch/src/ASTExpression.java"; then
	echo "the line to break is gone from ASTExpression.java: update this script" >&2
	exit 1
fi
javac -nowarn -proc:none -encoding UTF-8 -cp "$jar" -d "$scratch/classes" "$scratch/src/ASTExpression.java"
cp "$jar" "$out"
chmod u+w "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar: $out"
