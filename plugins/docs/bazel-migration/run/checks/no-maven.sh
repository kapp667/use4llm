#!/usr/bin/env bash
# Claim (finish predicate point 1): Maven is gone from the build.
# Usage: no-maven.sh [tree]   (default: the repository in the current folder)
# Runs on: the files `git ls-files` lists in a git tree, or every file of a plain folder.
# Pass predicate: no `pom.xml`, `mvnw`, `mvnw.cmd` or `.mvn/` file exists, and no active script
#   calls Maven. An active script is a file under `.github/`, `ci/`, `use-assembly/`, `plugins/`,
#   `prototypes/` or `.claude/skills/` that runs: a shell script (`.sh`, `.bash`), a Python script
#   (`.py`), a YAML file (`.yml`, `.yaml`), a Starlark file (`.bzl`, `.bazel`, `BUILD`), or a file
#   with no extension that starts with `#!`. It calls Maven when a line that is not a comment
#   runs `mvn` or `mvnw`. Exit 0 on pass, 1 on fail with one line per hit.
# Not counted, each for its own reason:
#   - `*.md`: prose, never run.
#   - Data and saved output (`.tsv`, `.txt`, `.json`, and any extension the list above omits).
#     They run nothing. A log row or a captured shell session that names `mvn` is a record.
#   - `plugins/docs/bazel-migration/run/`: the run record of this migration. Its decision rows,
#     evidence and run-once checks name Maven because they describe or run the Maven base.
#     They are history. No build runs them.
#   - `plugins/docs/ci-map/`: the CI map of the Maven-era commit 78c82915, as its README says.
#     Nothing in the build runs it, and plans and records cite its data.
#   - `ci/workflow_shape_test.py` and `.claude/skills/verify-build/scripts/u6-plants.py`, by
#     path only. The first holds the `MAVEN` pattern that fails a workflow calling Maven. The
#     second plants a Maven call to prove that pattern catches it. They name Maven to forbid it.
# Broken variants: a clean tree with one `mvn` call in a script under `prototypes/` (`run-all.sh`
#   runs it), and the repository before U10, where scripts under `prototypes/` called Maven.
set -u
tree=${1:-.}
cd "$tree" || exit 2
if [ -e .git ]; then files=$(git ls-files); else files=$(find . -type f | sed 's|^\./||'); fi
runs() { # does file $1 run? by extension, or by a `#!` first line when it has none
	case "${1##*/}" in
	*.sh | *.bash | *.py | *.yml | *.yaml | *.bzl | *.bazel | BUILD) return 0 ;;
	*.*) return 1 ;;
	esac
	[ "$(head -c2 "$1" 2>/dev/null)" = '#!' ]
}
hits=0
while IFS= read -r f; do
	case "$f" in
	pom.xml | */pom.xml | mvnw | mvnw.cmd | .mvn/*) echo "MAVEN FILE $f"; hits=$((hits + 1)) ;;
	plugins/docs/bazel-migration/run/* | plugins/docs/ci-map/* | *.md) ;;
	ci/workflow_shape_test.py | .claude/skills/verify-build/scripts/u6-plants.py) ;;
	.github/* | ci/* | use-assembly/* | plugins/* | prototypes/* | .claude/skills/*)
		runs "$f" || continue
		n=$(grep -nE '(^|[^A-Za-z0-9_./-])(\./)?mvnw?([^A-Za-z0-9_.-]|$)' "$f" 2>/dev/null | grep -vE '^[0-9]+:[[:space:]]*(#|//)' | head -1)
		[ -n "$n" ] && { echo "CALLS MAVEN $f:${n%%:*}"; hits=$((hits + 1)); } ;;
	esac
done <<<"$files"
[ $hits -eq 0 ] && { echo "PASS: no Maven file and no script that calls Maven"; exit 0; }
echo "FAIL: $hits hits"; exit 1
