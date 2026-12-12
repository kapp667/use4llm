#!/usr/bin/env bash
# The checks of the TLA+ plugin that its Maven build does not run, as the sh_test //plugins/TlaPlugin:gate_test.
#
# Error Prone (spec A15): each planted source must fail to compile with the javacopts of TlaPlugin that
# build/generated/expected.json records, and the output must name its rule and its file. The expected.json
# must say errorprone = true and carry the two -Xep rules.
# Checkstyle (spec C6): the planted sources must fail Checkstyle, each with its rule at its line.
#
# Every input is a runfile named by a GATE_* variable of the BUILD file: the locked jars, the checked-in
# model, the planted sources. No download. Exit 0 when every step passes, 1 when a step fails, 2 on a
# missing input.
set -euo pipefail

die() {
	echo "gate: $1" >&2
	exit "${2:-1}"
}

# A runfile of the test, by the path that rlocationpath printed.
runfile() {
	printf '%s/%s' "$TEST_SRCDIR" "$1"
}

for v in GATE_EXPECTED GATE_EP_PATH GATE_LIBS GATE_PLANTED_EP GATE_PLANTED_CS GATE_CHECKSTYLE GATE_CONFIG; do
	[ -n "${!v:-}" ] || die "missing input: $v" 2
done

# The JDK of the toolchain is among the runfiles: its javac and java.
JAVAC=$(find -L "$TEST_SRCDIR" -path '*/bin/javac' -type f 2>/dev/null | head -n 1)
JAVA=$(find -L "$TEST_SRCDIR" -path '*/bin/java' -type f 2>/dev/null | head -n 1)
[ -n "$JAVAC" ] && [ -n "$JAVA" ] || die "missing input: the toolchain's javac and java" 2

WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

# Step 1: expected.json. TlaPlugin is Error Prone on, its javacopts carry the plugin argument with both
# -Xep rules, and the copts are read as the build passes them: one argument per element.
EXP=$(runfile "$GATE_EXPECTED")
block=$(sed -n '/^    "plugins\/TlaPlugin": {/,/^    }/p' "$EXP")
[ -n "$block" ] || die "expected.json has no plugins/TlaPlugin module" 2
ep=$(grep -o '"errorprone": *\(true\|false\)' <<< "$block" | head -n 1 | sed 's/.*: *//')
if [ "$ep" != true ]; then
	die "expected.json: plugins/TlaPlugin has errorprone = $ep, the gate needs true (a module moved to ep_off)"
fi
mapfile -t COPTS < <(sed -n '/"javacopts": \[/,/\]/p' <<< "$block" | sed -n 's/^ *"\(.*\)",\{0,1\}$/\1/p')
[ "${#COPTS[@]}" -gt 0 ] || die "expected.json: plugins/TlaPlugin has no javacopts" 2
printf '%s\n' "${COPTS[@]}" | grep -q -- '-Xplugin:ErrorProne.*-Xep:CheckReturnValue:ERROR' \
	|| die "expected.json: the plugin argument of plugins/TlaPlugin lacks -Xep:CheckReturnValue:ERROR"
printf '%s\n' "${COPTS[@]}" | grep -q -- '-Xplugin:ErrorProne.*-Xep:UnusedVariable:ERROR' \
	|| die "expected.json: the plugin argument of plugins/TlaPlugin lacks -Xep:UnusedVariable:ERROR"
step_ok() { echo "gate: $1 ok"; }
step_ok expected-json

# The classpaths: the processor path of Error Prone and the libraries of TlaPlugin.
EP_PATH=""
for p in $GATE_EP_PATH; do EP_PATH="${EP_PATH:+$EP_PATH:}$(runfile "$p")"; done
CP=""
for p in $GATE_LIBS; do CP="${CP:+$CP:}$(runfile "$p")"; done

EXPORTS=()
for pkg in api code comp file main model parser processing tree util; do
	EXPORTS+=("-J--add-exports=jdk.compiler/com.sun.tools.javac.$pkg=ALL-UNNAMED")
done

# Step 2: the planted Error Prone sources. Each must fail to compile, naming its rule and its file.
rule_of() {
	case "$(basename "$1")" in
	DropsResult.java) echo CheckReturnValue ;;
	UnusedLocal.java) echo UnusedVariable ;;
	*) die "no Error Prone rule is named for $1" 2 ;;
	esac
}
mkdir -p "$WORK/planted-errorprone"
for p in $GATE_PLANTED_EP; do
	file=$(runfile "$p")
	tag=$(rule_of "$file")
	if out=$("$JAVAC" "${EXPORTS[@]}" --release 21 -encoding UTF-8 -processorpath "$EP_PATH" -cp "$CP" \
		-d "$WORK/planted-errorprone" "${COPTS[@]}" "$file" 2>&1); then
		die "planted-errorprone: $file compiled; Error Prone must refuse it with [$tag]"
	fi
	if ! grep -q "\[$tag\]" <<< "$out" || ! grep -q "$(basename "$file")" <<< "$out"; then
		echo "$out" >&2
		die "planted-errorprone: the output for $file lacks [$tag] or the file name"
	fi
done
step_ok planted-errorprone

# Step 3: the planted Checkstyle sources. Checkstyle must refuse each, naming its rule and its line.
CHECKSTYLE=$(runfile "$GATE_CHECKSTYLE")
CONFIG=$(runfile "$GATE_CONFIG")
for p in $GATE_PLANTED_CS; do
	file=$(runfile "$p")
	case "$(basename "$file")" in
	Suppressed.java) tag=SuppressWarnings; needle='@SuppressWarnings' ;;
	IgnoredName.java) tag=LocalVariableName; needle='var unused' ;;
	*) die "no Checkstyle rule is named for $file" 2 ;;
	esac
	line=$(grep -n -- "$needle" "$file" | head -n 1 | cut -d: -f1)
	if out=$("$JAVA" -jar "$CHECKSTYLE" -c "$CONFIG" "$file" 2>&1); then
		die "planted-checkstyle: Checkstyle accepted $file; it must refuse it with [$tag]"
	fi
	if ! grep -q "\[$tag\]" <<< "$out" || ! grep -q "$(basename "$file"):$line:" <<< "$out"; then
		echo "$out" >&2
		die "planted-checkstyle: the output for $file lacks [$tag] at line $line"
	fi
done
step_ok planted-checkstyle
