#!/usr/bin/env bash
# Builds a broken variant of use-gui.jar, to show that the failed call check can fail.
# Usage: make-broken-jar.sh <jar> <out jar>
# The broken `MSystem.evaluatePostConditions` has the old fault: it pushes `result` onto the bindings of the
# caller instead of a copy, and pops it after the loop. A postcondition that throws then skips the pop, and the
# caller of a query reads the callee's `self`. The checkout stays unchanged: the patched class is compiled in a
# scratch folder and replaces the class in a copy of the jar.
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
sed -e 's/: new VarBindings(ctx\.varBindings()));/: ctx.varBindings());/' \
	-e '/operationCall\.setPostConditionsCheckResult(results);/i\
		if (!operationCall.requiresVariableFrameInEnvironment() \&\& operationCall.getResultValue() != null) {\
			b.pop();\
		}' "$src" >"$scratch/src/MSystem.java"
if grep -q 'new VarBindings(ctx\.varBindings())' "$scratch/src/MSystem.java" || ! grep -q 'b\.pop();' "$scratch/src/MSystem.java"; then
	echo "the lines to break are gone from MSystem.java: update this script" >&2
	exit 1
fi
javac -nowarn -proc:none -cp "$jar" -d "$scratch/classes" "$scratch/src/MSystem.java"
cp "$jar" "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar: $out"
