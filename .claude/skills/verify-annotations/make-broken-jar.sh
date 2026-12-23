#!/usr/bin/env bash
# Builds a broken variant of use-gui.jar, to show that the annotation check can fail.
# Usage: make-broken-jar.sh neighbour|assocclass <jar> <out jar>
#   neighbour    the parser compares an annotation name only with the annotation just before it
#   assocclass   an association class does not take its annotations
# The checkout stays unchanged: the patched class is compiled in a scratch folder and replaces the class in a copy of
# the jar. `neighbour` patches the generated parser, so it needs `bazel build //use-core:antlr3_USE` first.
set -euo pipefail
if [ "$#" -ne 3 ]; then
	sed -n '3,5p' "$0" >&2
	exit 2
fi
jar=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
out=$(mkdir -p "$(dirname "$3")" && cd "$(dirname "$3")" && pwd)/$(basename "$3")
repo=$(cd "$(dirname "$0")/../../.." && pwd)
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch/src" "$scratch/classes"
package=org/tzi/use/parser/use
case "$1" in
neighbour)
	srcjar=$repo/bazel-bin/use-core/antlr3_USE.srcjar
	[ -f "$srcjar" ] || { echo "missing input: $srcjar" >&2; exit 2; }
	unzip -q "$srcjar" "$package/USEParser.java" -d "$scratch"
	src=$scratch/$package/USEParser.java
	# The set of names holds only the name of the annotation just before.
	pattern='s/if (!names\.add(\(.*\)))$/boolean repeated = names.contains(\1); names.clear(); names.add(\1); if (repeated)/'
	;;
assocclass)
	src=$repo/use-core/src/main/java/$package/ASTAssociationClass.java
	pattern='/this\.genAnnotations( fAssocClass );/d'
	;;
*)
	echo "unknown variant: $1" >&2
	exit 2
	;;
esac
patched=$scratch/src/$(basename "$src")
sed "$pattern" "$src" >"$patched"
if cmp -s "$src" "$patched"; then
	echo "the line to break is gone from $(basename "$src"): update this script" >&2
	exit 1
fi
javac -nowarn -proc:none -cp "$jar" -d "$scratch/classes" "$patched"
cp "$jar" "$out"
chmod u+w "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar: $out"
