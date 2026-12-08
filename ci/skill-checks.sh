#!/usr/bin/env bash
# Run every verification skill check against the jar built from this checkout.
# Usage: ci/skill-checks.sh <use home>   (the use-7.5.0 folder, with etc/use.properties)
# Needs use-gui/target/use-gui.jar (mvn -q -B -pl use-core,use-gui -am package -DskipTests).
# Runs, in order: verification-sync.sh, the verify-use journeys (prove.sh), then the formal checks
# with their default scope. Prints PASS or FAIL for each with its run time, and ALL SKILL CHECKS PASS at the
# end. Exits 1 on the first failure.
set -uo pipefail

[ "$#" -eq 1 ] || { sed -n '2,6p' "$0" >&2; exit 2; }
[ -f "$1/etc/use.properties" ] || { echo "$1 is not a USE home (no etc/use.properties)" >&2; exit 2; }
cd "$(dirname "${BASH_SOURCE[0]}")/.."
export USE_HOME="$(cd "$1" && pwd)"
[ -f use-gui/target/use-gui.jar ] || { echo "no use-gui/target/use-gui.jar; build it first" >&2; exit 2; }
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

run() { # run <name> <command...>
	local name="$1" t0=$SECONDS; shift
	if "$@" >"$work/$name.log" 2>&1; then
		echo "PASS $name ($((SECONDS - t0))s)"
	else
		echo "FAIL $name ($((SECONDS - t0))s)"; tail -n 40 "$work/$name.log"; exit 1
	fi
}

run verification-sync bash ci/verification-sync.sh
run verify-use bash .claude/skills/verify-use/scripts/prove.sh "$work/verify-use"
run verify-label-transparency python3 -I .claude/skills/verify-label-transparency/label_transparency.py check --use-home "$USE_HOME"
run verify-assert-transparency python3 -I .claude/skills/verify-assert-transparency/assert_transparency.py check --use-home "$USE_HOME"
run verify-powerset python3 -I .claude/skills/verify-powerset/powerset_check.py check --use-home "$USE_HOME"
run verify-map python3 -I .claude/skills/verify-map/map_check.py check --use-home "$USE_HOME"
run verify-constants python3 -I .claude/skills/verify-constants/constants_check.py check --use-home "$USE_HOME"
run verify-goto python3 -I .claude/skills/verify-goto/goto_check.py check --use-home "$USE_HOME"
run verify-await python3 -I .claude/skills/verify-await/await_check.py check --use-home "$USE_HOME"
run verify-process python3 -I .claude/skills/verify-process/process_check.py check --use-home "$USE_HOME"
echo "ALL SKILL CHECKS PASS"
