#!/usr/bin/env bash
# Builds a broken variant of use-gui.jar, to show that the failed call check can fail.
# Usage: make-broken-jar.sh <jar> <out jar>
# The broken `MSystem.enterQueryOperation` keeps a call that it refuses on the call stack. The checkout stays
# unchanged: the patched class is compiled in a scratch folder and replaces the class in a copy of the jar.
set -euo pipefail
if [ "$#" -ne 2 ]; then
	echo "usage: make-broken-jar.sh <jar> <out jar>" >&2
	exit 2
fi
jar=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
out=$(mkdir -p "$(dirname "$2")" && cd "$(dirname "$2")" && pwd)/$(basename "$2")
repo=$(cd "$(dirname "$0")/../../.." && pwd)
src=$repo/use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch/src" "$scratch/classes"
sed -e '/public void enterQueryOperation(/,/^\t}/{/removeFromCallStack(operationCall);/d;}' "$src" >"$scratch/src/MSystem.java"
if [ "$(grep -c 'removeFromCallStack(operationCall);' "$scratch/src/MSystem.java")" -ne \
	"$(($(grep -c 'removeFromCallStack(operationCall);' "$src") - 1))" ]; then
	echo "the line to break is gone from MSystem.java: update this script" >&2
	exit 1
fi
javac -nowarn -proc:none -cp "$jar" -d "$scratch/classes" "$scratch/src/MSystem.java"
cp "$jar" "$out"
chmod u+w "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar: $out"
