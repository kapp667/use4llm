#!/usr/bin/env bash
# Public journey: .claude/skills/verify-tla-plugin-model/planted-routes.md
# Hidden check of guard unit lot P. It plants routes 1, 5 and 8 into real src/main classes of a copy of the checkout, runs
# TlaPlugin/gate.sh on each copy, and passes only when the gate fails with one line per planted route that names the rule
# and the class:
#   route 1 (file I/O in core): a JUnit failure line "violation R7a core: ... core.Names ... java.nio.file.Files"
#   route 5 (a public nested class that no signature names): "violation R8: ... SpecWriter$Raw" and R9's "public nested class"
#   route 8 (a dropped result in core): javac's "CheckPlanner.java:<line>: error: [CheckReturnValue]"
# Routes 1 and 5 share one copy, because they fail in JUnit. Route 8 fails the main compile, which stops the gate before
# JUnit, so it needs its own copy.
# Usage: planted-gate.sh <checkout> <USE home> <tla2tools.jar> <work dir>
set -uo pipefail
if [ "$#" -ne 4 ]; then
	echo "usage: planted-gate.sh <checkout> <USE home> <tla2tools.jar> <work dir>" >&2
	exit 2
fi
CHECKOUT=$(cd "$1" && pwd)
USE_HOME=$(cd "$2" && pwd)
TLC_JAR=$(cd "$(dirname "$3")" && pwd)/$(basename "$3")
WORK=$(mkdir -p "$4" && cd "$4" && pwd)
SRC=TlaPlugin/src/main/java/org/tzi/use/tla
COPIES=()
failed=0

cleanup() {
	for c in "${COPIES[@]}"; do
		git -C "$CHECKOUT" worktree remove --force "$c" > /dev/null 2>&1 || rm -rf "$c"
	done
}
trap cleanup EXIT

make_copy() {
	local dir
	dir=$(mktemp -d "$WORK/planted-copy.XXXXXX")
	rmdir "$dir"
	git -C "$CHECKOUT" worktree add --detach "$dir" HEAD > /dev/null 2>&1 || {
		echo "planted-gate: cannot copy the checkout" >&2
		exit 2
	}
	COPIES+=("$dir")
	echo "$dir"
}

# Inserts text before the last closing brace of a Java file.
plant() {
	python3 - "$1" "$2" << 'PY'
import sys
path, text = sys.argv[1], sys.argv[2]
src = open(path, encoding="utf-8").read()
at = src.rstrip().rfind("}")
open(path, "w", encoding="utf-8", newline="\n").write(src[:at] + text + "\n" + src[at:])
PY
}

expect() {
	local label=$1 output=$2 pattern=$3
	if grep -Eq "$pattern" <<< "$output"; then
		echo "planted-gate: ok   $label"
	else
		echo "planted-gate: FAIL $label: no line matches $pattern" >&2
		failed=1
	fi
}

run_gate() {
	local copy=$1 out status=0
	out=$(bash "$copy/TlaPlugin/gate.sh" "$USE_HOME" "$TLC_JAR" "$WORK/gate" 2>&1) || status=$?
	GATE_STATUS=$status
	GATE_OUT=$out
	echo "$out" > "$WORK/planted-gate-$(basename "$copy").log"
}

# Routes 1 and 5.
copy=$(make_copy)
plant "$copy/$SRC/core/Names.java" '
	static void plantedWrite(java.nio.file.Path path) throws java.io.IOException {
		java.nio.file.Files.writeString(path, "x");
	}'
plant "$copy/$SRC/store/SpecWriter.java" '
	public static final class Raw {
	}'
run_gate "$copy"
if [ "$GATE_STATUS" -eq 0 ]; then
	echo "planted-gate: FAIL routes 1 and 5: the gate passed with both routes planted" >&2
	failed=1
else
	echo "planted-gate: ok   routes 1 and 5: the gate failed (exit $GATE_STATUS)"
fi
expect "route 1 names R7a and the class" "$GATE_OUT" 'violation R7a core: .*org\.tzi\.use\.tla\.core\.Names.*java\.nio\.file\.Files'
expect "route 5 names R8 and the class" "$GATE_OUT" 'violation R8: .*org\.tzi\.use\.tla\.store\.SpecWriter\$Raw'
expect "route 5 names R9 and the class" "$GATE_OUT" 'extra org\.tzi\.use\.tla\.store\.SpecWriter: public nested class org\.tzi\.use\.tla\.store\.SpecWriter\$Raw'

# Route 8.
copy=$(make_copy)
plant "$copy/$SRC/core/CheckPlanner.java" '
	static void plantedDrop() {
		TlaGenerator.generate(null);
	}'
run_gate "$copy"
if [ "$GATE_STATUS" -eq 0 ]; then
	echo "planted-gate: FAIL route 8: the gate passed with the route planted" >&2
	failed=1
else
	echo "planted-gate: ok   route 8: the gate failed (exit $GATE_STATUS)"
fi
expect "route 8 names the rule and the class" "$GATE_OUT" 'CheckPlanner\.java:[0-9]+: error: \[CheckReturnValue\]'

if [ "$failed" -ne 0 ]; then
	echo "planted-gate: FAILED" >&2
	exit 1
fi
echo "planted-gate: PASSED"
