#!/usr/bin/env bash
# Check that each plugin verification skill still describes the code it covers, without running it.
# Usage: ci/plugin-skill-sync.sh [head]   (head defaults to HEAD; the history must be complete)
# For each .claude/skills/verify-tla-plugin*/SKILL.md, read the "## Coverage record" section: the covered files
# (first table column, in backticks) and the "Sync commit: `<sha>`" line. List the covered files that changed
# between the sync commit and head.
#   IN SYNC <skill>                       nothing covered changed
#   STALE <skill>/SKILL.md: <files>       rerun the skill, then move its sync commit (pstack maintain-*-skill)
#   FAIL <skill>/SKILL.md: <reason>       no coverage record, no sync commit, no covered file, or an unknown commit
# Exits 1 if any skill is stale or malformed, else 0. Adapted from ci/verification-sync.sh of the USE fork.
set -uo pipefail

[ "$#" -le 1 ] || { sed -n '3p' "$0" >&2; exit 2; }
cd "${BUILD_WORKSPACE_DIRECTORY:-$(dirname "${BASH_SOURCE[0]}")/..}" || exit 2
head="${1:-HEAD}"
git rev-parse --verify --quiet "$head^{commit}" >/dev/null || { echo "ERROR: no commit $head" >&2; exit 2; }
bad=0

for md in .claude/skills/verify-tla-plugin*/SKILL.md; do
	skill="$(basename "$(dirname "$md")")"
	if ! grep -q '^## Coverage record' "$md"; then echo "FAIL $md: no \"## Coverage record\" section"; bad=1; continue; fi
	# The section runs from "## Coverage record" to the next "## " heading.
	section="$(awk '/^## Coverage record/{on=1; next} /^## /{on=0} on' "$md")"
	# shellcheck disable=SC2016 # the backticks are literal Markdown
	sha="$(printf '%s\n' "$section" | sed -n 's/^Sync commit: `\([0-9a-f]\{7,40\}\)`.*/\1/p' | head -1)"
	# shellcheck disable=SC2016
	covered="$(printf '%s\n' "$section" | sed -n 's/^| `\([^`]*\)` |.*/\1/p')"
	if [ -z "$sha" ]; then echo "FAIL $md: no \"Sync commit: \`<sha>\`\" line"; bad=1; continue; fi
	if [ -z "$covered" ]; then echo "FAIL $md: no covered file in the coverage table"; bad=1; continue; fi
	if ! git rev-parse --verify --quiet "$sha^{commit}" >/dev/null; then
		echo "FAIL $md: sync commit $sha is not in the history (fetch the full history)"; bad=1; continue
	fi
	mapfile -t paths <<<"$covered"
	files="$(git diff --name-only "$sha" "$head" -- "${paths[@]}" | paste -sd' ' -)"
	if [ -n "$files" ]; then
		echo "STALE $md: $files changed after sync commit $sha; rerun the skill, then move its sync commit"; bad=1
	else
		echo "IN SYNC $skill"
	fi
done
exit "$bad"
