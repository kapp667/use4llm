#!/usr/bin/env bash
# Builds a broken variant of use-gui.jar, to show that the import check can fail.
# Usage: make-broken-jar.sh <variant> <jar> <out jar>
#   ignored        a failed import returns with no error, so the importing model loads without it
#   uncounted      a failed import of an imported file prints its error but is not counted
#   never-cleaned  a file stays in the set of files in progress after its compilation
#   forgotten      the files that failed are not remembered
# The checkout stays unchanged: the patched class is compiled in a scratch folder and replaces the class in a copy
# of the jar.
set -euo pipefail
if [ "$#" -ne 3 ]; then
	echo "usage: make-broken-jar.sh ignored|uncounted|never-cleaned|forgotten <jar> <out jar>" >&2
	exit 2
fi
jar=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
out=$(mkdir -p "$(dirname "$3")" && cd "$(dirname "$3")" && pwd)/$(basename "$3")
repo=$(cd "$(dirname "$0")/../../.." && pwd)
file=ASTImportStatement.java
case "$1" in
ignored) edit='s/throw importedModelHasErrors();/return;/' ;;
uncounted) file=ASTModel.java edit='s/localContext\.reportError(fName, e);/localContext.getErr().println(e.getMessage());/' ;;
never-cleaned) edit='/importContext\.removeModelBeingCompiled(/d' ;;
forgotten) edit='/importContext\.addModelWithErrors(/d' ;;
*) echo "unknown variant: $1" >&2; exit 2 ;;
esac
src=$repo/use-core/src/main/java/org/tzi/use/parser/use/$file
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch/src" "$scratch/classes"
sed "$edit" "$src" >"$scratch/src/$file"
if cmp -s "$src" "$scratch/src/$file"; then
	echo "the line to break is gone from $file: update this script" >&2
	exit 1
fi
javac -nowarn -proc:none -cp "$jar" -d "$scratch/classes" "$scratch/src/$file"
cp "$jar" "$out"
chmod u+w "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar ($1): $out"
