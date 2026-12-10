#!/usr/bin/env bash
# Run the script layer of every plugin verification skill, with no agent.
# Usage: ci/plugin-skills.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>
# Each folder .claude/skills/verify-tla-plugin*/ must hold a ci.sh that takes these four arguments, so a
# new skill runs with no list to update. Each ci.sh gets its own empty work folder and its time is printed:
#   PASS <skill> <seconds>s   or   FAIL <skill> <seconds>s (exit <code>)   or   FAIL <skill>: no ci.sh
# Exits 1 when a skill fails or has no ci.sh.
set -uo pipefail
[ "$#" -eq 4 ] || { sed -n '3p' "$0" >&2; exit 2; }
repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
home=$(cd "$1" && pwd); jar=$(realpath "$2"); tlc=$(realpath "$3"); work=$(mkdir -p "$4" && cd "$4" && pwd)
bad=0; summary=()
for dir in "$repo"/.claude/skills/verify-tla-plugin*/; do
	skill=$(basename "$dir")
	if [ ! -x "$dir/ci.sh" ]; then summary+=("FAIL $skill: no ci.sh"); bad=1; continue; fi
	rm -rf "${work:?}/$skill" && mkdir -p "$work/$skill"
	echo "== $skill"
	start=$SECONDS
	"$dir/ci.sh" "$home" "$jar" "$tlc" "$work/$skill"
	code=$?
	if [ "$code" -eq 0 ]; then summary+=("PASS $skill $((SECONDS - start))s")
	else summary+=("FAIL $skill $((SECONDS - start))s (exit $code)"); bad=1; fi
done
printf '%s\n' "${summary[@]}"
exit "$bad"
