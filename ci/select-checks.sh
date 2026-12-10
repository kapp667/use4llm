#!/usr/bin/env bash
# Select the pull request checks that the changed files reach, by the rows of ci/check-map.tsv.
# Usage: ci/select-checks.sh <base> <head>
# The changed files are those of git diff <base>...<head>, renames counted as a deletion and an
# addition. Each file takes the targets of the first row whose glob matches it. A file that no row
# matches selects every check. Prints three lines, in the format of $GITHUB_OUTPUT:
#   modules=<the -pl list of Maven modules, empty when none. "." is the root, the parent of every module>
#   use-skills=<true|false>
#   tla-prototype=<true|false>
# The light checks always run, so they are not printed. Exits 2 on a row with an unknown target.
set -euo pipefail

[ "$#" -eq 2 ] || { sed -n '3p' "$0" >&2; exit 2; }
cd "$(dirname "${BASH_SOURCE[0]}")/.."
scripts=" light use-skills tla-prototype "

globs=() targets=() n=0
while IFS=$'\t' read -r glob target; do
	n=$((n + 1))
	case "$glob" in '' | '#'*) continue ;; esac
	IFS=, read -ra ts <<<"$target"
	for t in "${ts[@]}"; do
		[[ $scripts == *" $t "* ]] || [ -f "$t/pom.xml" ] ||
			{ echo "ci/check-map.tsv:$n: $t is neither a script check nor a folder with a pom.xml" >&2; exit 2; }
	done
	globs+=("$glob") targets+=("$target")
done <ci/check-map.tsv

changed="$(mktemp)"
trap 'rm -f "$changed"' EXIT
git diff --name-only --no-renames -z "$1...$2" >"$changed"

declare -A selected=()
while IFS= read -r -d '' file; do
	match=all
	for i in "${!globs[@]}"; do
		# shellcheck disable=SC2053 # the right side is the row's glob
		if [[ $file == ${globs[i]} ]]; then match="${targets[i]}"; break; fi
	done
	IFS=, read -ra ts <<<"$match"
	for t in "${ts[@]}"; do selected[$t]=1; done
done <"$changed"

if [ -n "${selected[all]:-}" ]; then
	printf 'modules=.\nuse-skills=true\ntla-prototype=true\n'
	exit 0
fi
modules=()
for t in "${!selected[@]}"; do
	[[ $scripts == *" $t "* ]] || modules+=("$t")
done
echo "modules=$(printf '%s\n' "${modules[@]}" | sort | paste -sd, -)"
for s in use-skills tla-prototype; do
	if [ -n "${selected[$s]:-}" ]; then echo "$s=true"; else echo "$s=false"; fi
done
