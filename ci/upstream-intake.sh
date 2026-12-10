#!/usr/bin/env bash
# List the upstream USE commits that use4llm has not reviewed yet. use4llm is a hard fork: upstream
# is never merged, and the commits kept from this list are taken with `git cherry-pick -x`.
# Usage: ci/upstream-intake.sh [<repository> [<branch>]]
#   (defaults: https://github.com/useocl/use and main)
# Fetches <branch> of <repository> into this repository (FETCH_HEAD only, no remote, no ref) and
# prints, on standard output:
#   range <mark>..<tip>                 the mark of ci/upstream-intake-mark and the fetched tip
#   <commit> <subject>                  one line per non-merge commit of <mark>..<tip>, oldest first
#   <TAB><status><TAB><path>            the files that commit touches, as git diff-tree --name-status
# Merge commits are left out: their changes arrive through the commits they merge.
# Exits 1, printing nothing on standard output, when the mark is not an ancestor of the tip.
set -euo pipefail

repository="${1:-https://github.com/useocl/use}"
branch="${2:-main}"
cd "$(dirname "${BASH_SOURCE[0]}")/.."

mark="$(tr -d '[:space:]' < ci/upstream-intake-mark)"
git fetch -q --no-tags "$repository" "$branch"
tip="$(git rev-parse FETCH_HEAD)"
git rev-parse --verify -q "$mark^{commit}" > /dev/null || {
	echo "upstream-intake: the mark $mark is not a commit of $repository $branch" >&2
	exit 1
}
git merge-base --is-ancestor "$mark" "$tip" || {
	echo "upstream-intake: the mark $mark is not an ancestor of $repository $branch ($tip); upstream history was rewritten or the mark is wrong" >&2
	exit 1
}

echo "range $mark..$tip"
for c in $(git rev-list --reverse --topo-order --no-merges "$mark..$tip"); do
	git show -s --format='%H %s' "$c"
	git diff-tree --no-commit-id -r --name-status "$c" | sed 's/^/\t/'
done
