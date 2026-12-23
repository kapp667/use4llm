#!/usr/bin/env bash
# Builds a broken variant of use-gui.jar, to show that the shell pause check can fail.
# Usage: make-broken-jar.sh <jar> <out jar>
# The broken `Shell` chooses the input once, before it reads a command, as it did before the fix of #302: the
# pause then reads from a file that has already ended. The checkout stays unchanged: the patched class is compiled
# in a scratch folder and replaces the class in a copy of the jar.
set -euo pipefail
if [ "$#" -ne 2 ]; then
	echo "usage: make-broken-jar.sh <jar> <out jar>" >&2
	exit 2
fi
jar=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
out=$(mkdir -p "$(dirname "$2")" && cd "$(dirname "$2")" && pwd)/$(basename "$2")
repo=$(cd "$(dirname "$0")/../../.." && pwd)
src=$repo/use-gui/src/main/java/org/tzi/use/main/shell/Shell.java
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch/src" "$scratch/classes"
sed -e '/^\t*fReadline = fReadlineStack\.getCurrentReadline();$/d' \
	-e 's/line = fReadline\.readline(usedPrompt);/line = fReadlineStack.getCurrentReadline().readline(usedPrompt);/' \
	-e 's/line = readline(PROMPT);/fReadline = fReadlineStack.getCurrentReadline(); line = readline(PROMPT);/' \
	"$src" >"$scratch/src/Shell.java"
if ! grep -q 'fReadline = fReadlineStack.getCurrentReadline(); line = readline(PROMPT);' "$scratch/src/Shell.java" ||
	! grep -q 'line = fReadlineStack.getCurrentReadline().readline(usedPrompt);' "$scratch/src/Shell.java"; then
	echo "the lines to break are gone from Shell.java: update this script" >&2
	exit 1
fi
javac -nowarn -proc:none -encoding UTF-8 -cp "$jar" -d "$scratch/classes" "$scratch/src/Shell.java"
cp "$jar" "$out"
chmod u+w "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar: $out"
