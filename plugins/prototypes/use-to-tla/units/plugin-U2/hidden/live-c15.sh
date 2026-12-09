#!/usr/bin/env bash
# Hidden live check of U2 (claim C15): the edge core -> read in the self-model is caught by the gate.
# Public journey: .claude/skills/verify-tla-plugin-model/mutants.tsv#edge-core-read
# Usage: live-c15.sh <repo root> <USE home> <tla2tools.jar> <libs dir> <scratch dir>
# Copies the repo to <scratch dir>/copy, adds `insert (core, modelReader) into Uses;` to build() in
# TlaPlugin/model/tla-plugin.use, runs TlaPlugin/gate.sh and passes only when the gate
#   - exits 1,
#   - prints a drift line that names components.tsv,
#   - prints `generate: model check failed: Component::R2_OnlyShellUsesPorts`,
#   - prints `gate: drift FAILED`,
#   - prints no claims line.
set -euo pipefail

if [ "$#" -ne 5 ]; then
	echo "usage: live-c15.sh <repo root> <USE home> <tla2tools.jar> <libs dir> <scratch dir>" >&2
	exit 2
fi
REPO=$1
USE_HOME=$2
TLC_JAR=$3
LIBS=$4
SCRATCH=$5

rm -rf "$SCRATCH/copy" "$SCRATCH/work-c15"
mkdir -p "$SCRATCH/copy" "$SCRATCH/work-c15/libs"
(cd "$REPO" && tar --exclude=.git -cf - .) | (cd "$SCRATCH/copy" && tar -xf -)
cp "$LIBS"/* "$SCRATCH/work-c15/libs/"
# gate.sh runs shellcheck on `git ls-files`, so the copy is a repository of its own.
(cd "$SCRATCH/copy" && git init -q && git add -A >/dev/null 2>&1 || true)

MODEL="$SCRATCH/copy/TlaPlugin/model/tla-plugin.use"
sed -i 's/insert (shell, modelReader) into Uses;/insert (shell, modelReader) into Uses; insert (core, modelReader) into Uses;/' "$MODEL"
if ! grep -q 'insert (core, modelReader) into Uses;' "$MODEL"; then
	echo "live-c15: the model edit did not apply" >&2
	exit 2
fi

status=0
"$SCRATCH/copy/TlaPlugin/gate.sh" "$USE_HOME" "$TLC_JAR" "$SCRATCH/work-c15" >"$SCRATCH/gate-c15.out" 2>"$SCRATCH/gate-c15.err" || status=$?

fail=0
check() {
	if ! "$@"; then
		fail=1
	fi
}
echo "gate exit code: $status"
check test "$status" -eq 1
check grep -q 'gate: drift .*components\.tsv' "$SCRATCH/gate-c15.err"
check grep -q 'generate: model check failed: Component::R2_OnlyShellUsesPorts' "$SCRATCH/gate-c15.err"
check grep -q 'gate: drift FAILED' "$SCRATCH/gate-c15.err"
if grep -q '^claims ' "$SCRATCH/gate-c15.out"; then
	echo "live-c15: a claims line was printed" >&2
	fail=1
fi
if [ "$fail" -eq 0 ]; then
	echo "live-c15: PASS"
else
	echo "live-c15: FAIL (stderr tail follows)"
	grep -v 'Picked up' "$SCRATCH/gate-c15.err" | tail -5 | cut -c1-200
fi
exit "$fail"
