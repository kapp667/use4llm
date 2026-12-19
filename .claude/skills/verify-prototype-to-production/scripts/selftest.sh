#!/usr/bin/env bash
# Run check-run.py on each fixture and compare with the expected result.
# Exits 1 when a fixture gives another result, so a check that cannot fail is caught.
set -u
# Under Bazel the JDK and Python of the build come first on PATH (build/junit/tool_path.sh).
# shellcheck source=/dev/null
[ -z "${JUNIT_TOOLS:-}" ] || . "$TEST_SRCDIR/_main/build/junit/tool_path.sh"
here="$(cd "$(dirname "$0")" && pwd)"
fails=0
expect() { # <fixture> <expected exit> <line that must appear, or empty>
	out="$(python3 "$here/check-run.py" "$here/fixtures/$1")"
	code=$?
	echo "== $1 (exit $code)"
	echo "$out"
	if [ "$code" != "$2" ] || { [ -n "$3" ] && ! grep -q "^$3" <<<"$out"; }; then
		echo "SELFTEST FAIL $1: wanted exit $2 and a line starting '$3'"
		fails=$((fails + 1))
	fi
}
expect good 0 ""
expect skipped 1 "FAIL step 3: no gate row and no deviation row"
if command -v npx >/dev/null; then expect copied 1 "FAIL copy-check java"; fi
expect no-owner 1 "FAIL step 4: deviation with no owner row"
expect goal-drift 1 "FAIL goal:"
expect no-replan 1 "FAIL step 2: no replan row"
expect exit-restated 0 ""
expect exit-reverted 1 "FAIL exit:"
expect no-close 1 "FAIL unit scaffold: no unit-close row"
expect formal-missing 1 "FAIL unit scaffold: formal"
expect formal-none 1 "FAIL unit scaffold: formal=none: the scaffold makes no promise beyond its unit tests does not name a skill folder"
expect verify-no-skill 1 "FAIL unit scaffold: verify: no SKILL.md in .claude/skills/verify-prototype-to-production/scripts/fixtures/good/evidence"
expect hidden-no-journey 1 "FAIL unit scaffold: hidden check .claude/skills/verify-prototype-to-production/scripts/fixtures/hidden-no-journey/hidden/check.sh names no public journey"
expect journey-elsewhere 1 "FAIL unit scaffold: hidden check .claude/skills/verify-prototype-to-production/scripts/fixtures/journey-elsewhere/hidden/check.sh: journey .claude/skills/verify-prototype-to-production/scripts/fixtures/good/evidence/journeys/prints-name is not in the unit's verify or formal skill"
if command -v npx >/dev/null; then :; else echo "NOTE npx not found, the copied fixture cannot fail on the copy check"; fi
echo "selftest: $fails unexpected result(s)"
[ "$fails" = 0 ]
