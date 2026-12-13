#!/usr/bin/env bash
# Check that the verification skills still describe the code they cover, without running them.
# Usage: ci/verification-sync.sh [head]   (head defaults to HEAD; the history must be complete)
# For each .claude/skills/*/SKILL.md with a "## Coverage record" table and a "Sync commit: `<sha>`" line,
# list the covered files (first table column, in backticks) that changed between the sync commit and head.
#   IN SYNC <skill>            nothing covered changed
#   STALE <skill>: <files>     run pstack maintain-formal-verification-skill on it
# verify-use has a feature map and no coverage record. A change under the shell paths below since the last
# commit that touched .claude/skills/verify-use/ is only a NOTE: check that the feature map covers it.
# A malformed record (no sync commit, no file, unknown commit) fails with a message naming the skill.
# Exits 1 if any skill is stale or malformed, else 0.
set -uo pipefail

[ "$#" -le 1 ] || { sed -n '2,3p' "$0" >&2; exit 2; }
cd "${BUILD_WORKSPACE_DIRECTORY:-$(dirname "${BASH_SOURCE[0]}")/..}" || exit 2
head="${1:-HEAD}"
git rev-parse --verify --quiet "$head^{commit}" >/dev/null || { echo "ERROR: no commit $head" >&2; exit 2; }

shell_paths=(
	use-core/src/main/resources/grammars/
	use-core/src/main/java/org/tzi/use/uml/sys/soil/
	use-core/src/main/java/org/tzi/use/parser/soil/
	use-gui/src/main/java/org/tzi/use/main/shell/
)
bad=0

for md in .claude/skills/*/SKILL.md; do
	skill="$(basename "$(dirname "$md")")"
	# Came from use4llm-plugins, where no sync check read its record, which is prose and not a table.
	if [ "$skill" = verify-ocl-translation ]; then echo "SKIP $skill: its coverage record has no table"; continue; fi
	if ! grep -q '^## Coverage record' "$md"; then
		[ "$skill" = verify-use ] || continue
		last="$(git log -1 --format=%H "$head" -- .claude/skills/verify-use/)"
		if [ -z "$last" ]; then echo "FAIL $skill: no commit touches .claude/skills/verify-use/"; bad=1; continue; fi
		files="$(git diff --name-only "$last" "$head" -- "${shell_paths[@]}" | paste -sd' ' -)"
		if [ -n "$files" ]; then echo "NOTE $skill: $files; check the feature map covers them"; else echo "IN SYNC $skill"; fi
		continue
	fi
	# The section runs from "## Coverage record" to the next "## " heading.
	section="$(awk '/^## Coverage record/{on=1; next} /^## /{on=0} on' "$md")"
	# shellcheck disable=SC2016 # the backticks in the sed pattern are literal
	sha="$(printf '%s\n' "$section" | sed -n 's/^Sync commit: `\([0-9a-f]\{7,40\}\)`.*/\1/p' | head -1)"
	# shellcheck disable=SC2016 # the backticks in the sed pattern are literal
	covered="$(printf '%s\n' "$section" | sed -n 's/^| `\([^`]*\)` |.*/\1/p')"
	if [ -z "$sha" ]; then echo "FAIL $skill: malformed coverage record, no \"Sync commit: \`<sha>\`\" line"; bad=1; continue; fi
	if [ -z "$covered" ]; then echo "FAIL $skill: malformed coverage record, no covered file in the table"; bad=1; continue; fi
	if ! git rev-parse --verify --quiet "$sha^{commit}" >/dev/null; then
		echo "FAIL $skill: sync commit $sha is not in the history (fetch full history)"; bad=1; continue
	fi
	mapfile -t paths <<<"$covered"
	files="$(git diff --name-only "$sha" "$head" -- "${paths[@]}" | paste -sd' ' -)"
	if [ -n "$files" ]; then
		echo "STALE $skill: $files; run pstack maintain-formal-verification-skill on it"; bad=1
	else
		echo "IN SYNC $skill"
	fi
done
exit "$bad"
