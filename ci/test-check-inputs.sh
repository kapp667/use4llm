#!/usr/bin/env bash
# Check that each script reading the ModelValidator jar of the reactor refuses when the jar is
# absent: it exits 2, names the jar in "missing input: <path>", writes nothing and calls no build
# tool. Each script runs in an empty folder, with stubs of mvn, mvnw, javac and jar first on PATH
# that log any call.
# Usage: ci/test-check-inputs.sh
# Exits 1 when a script does otherwise, or when no script was checked.
set -uo pipefail
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/bin" "$tmp/dir"
for t in mvn mvnw javac jar; do
	printf '#!/bin/sh\necho "%s $*" >>"%s/calls"\nexit 1\n' "$t" "$tmp" >"$tmp/bin/$t"
	chmod +x "$tmp/bin/$t"
done
# verify-tla-plugin-model/ci.sh keeps the argument list that ci/plugin-skills.sh gives every ci.sh,
# so it finds the jar under its own checkout: run a copy in a checkout with no jar.
fake="$tmp/repo/.claude/skills/verify-tla-plugin-model"
mkdir -p "$fake"; cp "$root/.claude/skills/verify-tla-plugin-model/ci.sh" "$fake/"
d="$tmp/dir"; jar="$tmp/none/ModelValidatorPlugin.jar"
fail=0; n=0
check() { # name, expected path, command...
	local name="$1" want="$2" status; shift 2
	n=$((n + 1)); rm -rf "$tmp/run" "$tmp/calls"; mkdir -p "$tmp/run"
	(cd "$tmp/run" && PATH="$tmp/bin:$PATH" "$@") >"$tmp/out" 2>&1; status=$?
	if [ "$status" -ne 2 ] || ! grep -qxF "missing input: $want" "$tmp/out"; then
		echo "FAIL $name: exit $status, expected 2 and \"missing input: $want\""; sed -n '1,5p' "$tmp/out"; fail=1
	elif [ -e "$tmp/calls" ]; then
		echo "FAIL $name: called a build tool: $(cat "$tmp/calls")"; fail=1
	elif [ -n "$(find "$tmp/run" -mindepth 1 | sed -n 1p)" ]; then
		echo "FAIL $name: wrote $(find "$tmp/run" -mindepth 1 | sed -n 1p)"; fail=1
	else
		echo "PASS $name"
	fi
}
check translation-oracle "$jar" "$root/ci/translation-oracle/run.sh" "$d" "$jar" "$d" out
check gate "$jar" "$root/ci/gate.sh" "$d" "$jar" "$d" "$d" out
check setup "$jar" "$root/.claude/skills/verify-modelvalidator/scripts/setup.sh" "$d" "$jar" work
check verify-tla-plugin-model "$tmp/repo/plugins/ModelValidator/target/ModelValidatorPlugin.jar" \
	"$fake/ci.sh" "$d" "$d/TlaPlugin.jar" "$d/tla2tools.jar" work
[ "$n" -gt 0 ] || { echo "FAIL no script checked"; fail=1; }
[ "$fail" -eq 0 ] && echo "all $n scripts refuse a missing ModelValidator jar"
exit "$fail"
