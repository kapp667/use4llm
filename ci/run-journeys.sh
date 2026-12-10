#!/usr/bin/env bash
# Load a worktree's plugins/ModelValidator/target/ModelValidatorPlugin.jar, which the reactor builds,
# into a private USE and judge each journey of a folder, and nothing else. This is
# the quick check for the end-to-end journeys that ci/lead-gate.sh runs among its gates.
# Usage: ci/run-journeys.sh <worktree> <out dir> <journeys dir>
# Needs the USE release in $MV_CACHE (default $HOME/.cache/use4llm-gate), which a run of
# ci/lead-gate.sh fetches. Prints one PASS or FAIL line per journey. Exits 0 only if all pass.
set -uo pipefail
[ "$#" -eq 3 ] || { sed -n '2,7p' "$0" >&2; exit 2; }
use="${MV_CACHE:-$HOME/.cache/use4llm-gate}/use"
[ -d "$use" ] || { echo "$use not found: run ci/lead-gate.sh once" >&2; exit 2; }
wt="$(cd "$1" && pwd)"; mkdir -p "$2"; out="$(cd "$2" && pwd)"; hidden="$3"; cd "$wt" || exit 1
scripts=.claude/skills/verify-modelvalidator/scripts
"$scripts/setup.sh" "$use" "$wt/plugins/ModelValidator/target/ModelValidatorPlugin.jar" "$out/work" >"$out/setup.log" 2>&1 || { echo "FAIL setup"; tail -n 5 "$out/setup.log"; exit 1; }
fail=0
for j in "$hidden"/*/; do
	j="${j%/}"; n="$(basename "$j")"
	[ -e "$j/run.sh" ] && continue   # a USE journey, which ci/journeys/run-all.sh runs
	rm -rf "$out/e2e/$n"; mkdir -p "$out/e2e"
	"$scripts/drive.sh" "$out/work" "$j/model.use" "$j/journey.cmd" "$out/e2e/$n" >/dev/null 2>&1
	if xargs -a "$j/judge.args" "$scripts/judge.sh" "$out/e2e/$n" >"$out/$n.judge" 2>&1; then
		echo "PASS journey-$n"
	else
		echo "FAIL journey-$n"; tail -n 5 "$out/$n.judge"; fail=1
	fi
done
exit "$fail"
