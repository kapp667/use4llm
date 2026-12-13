#!/usr/bin/env bash
# Claim (finish predicate point 1): Maven is gone from the build.
# Usage: no-maven.sh [tree]   (default: the repository in the current folder)
# Runs on: the files `git ls-files` lists in a git tree, or every file of a plain folder.
# Pass predicate: no `pom.xml`, `mvnw`, `mvnw.cmd` or `.mvn/` file exists, and no active script
#   calls Maven. An active script is a file under `.github/`, `ci/`, `use-assembly/`, `plugins/`,
#   `prototypes/` or `.claude/skills/` that is not Markdown. It calls Maven when a line that is
#   not a comment runs `mvn` or `mvnw`. Exit 0 on pass, 1 on fail with one line per hit.
# Excluded: `plugins/docs/bazel-migration/run/`, the run record of this migration. Its decision
#   rows, evidence and run-once checks name Maven because they describe or run the Maven base.
#   They are history. No build runs them, so no one can copy a build call from them.
# Broken variants: the repository before U10, which has scripts under `prototypes/` and
#   `plugins/docs/ci-map/` that call Maven, and a clean tree with one `mvn` call in a script
#   under `prototypes/`.
set -u
tree=${1:-.}
cd "$tree" || exit 2
if [ -e .git ]; then files=$(git ls-files); else files=$(find . -type f | sed 's|^\./||'); fi
hits=0
while IFS= read -r f; do
	case "$f" in
	pom.xml | */pom.xml | mvnw | mvnw.cmd | .mvn/*) echo "MAVEN FILE $f"; hits=$((hits + 1)) ;;
	plugins/docs/bazel-migration/run/* | *.md) ;;
	.github/* | ci/* | use-assembly/* | plugins/* | prototypes/* | .claude/skills/*)
		n=$(grep -nE '(^|[^A-Za-z0-9_./-])(\./)?mvnw?([^A-Za-z0-9_.-]|$)' "$f" 2>/dev/null | grep -vE '^[0-9]+:[[:space:]]*(#|//)' | head -1)
		[ -n "$n" ] && { echo "CALLS MAVEN $f:${n%%:*}"; hits=$((hits + 1)); } ;;
	esac
done <<<"$files"
[ $hits -eq 0 ] && { echo "PASS: no Maven file and no script that calls Maven"; exit 0; }
echo "FAIL: $hits hits"; exit 1
