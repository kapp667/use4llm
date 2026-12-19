#!/usr/bin/env bash
# List the upstream USE commits that use4llm has not reviewed yet. use4llm is a hard fork: upstream
# is never merged, and the commits kept from this list are taken with `git cherry-pick -x`.
# Usage: ci/upstream-intake.sh [<repository> [<branch>]]
#   (defaults: https://github.com/useocl/use and main)
#    or: ci/upstream-intake.sh pick <commit>...
# Fetches <branch> of <repository> into this repository (FETCH_HEAD only, no remote, no ref) and
# prints, on standard output:
#   range <mark>..<tip>                 the mark of ci/upstream-intake-mark and the fetched tip
#   <commit> <subject>                  one line per non-merge commit of <mark>..<tip>, oldest first
#   <TAB><status><TAB><path>            the files that commit touches, as git diff-tree --name-status
# Merge commits are left out: their changes arrive through the commits they merge.
# Exits 1, printing nothing on standard output, when the mark is not an ancestor of the tip.
# The pick mode takes each commit, already fetched, with `git cherry-pick -x` onto HEAD, then strips
# the Claude-Session trailers and the session links from its message, which ci/hygiene.sh refuses.
set -euo pipefail

repository="${1:-https://github.com/useocl/use}"
branch="${2:-main}"
cd "$(dirname "${BASH_SOURCE[0]}")/.."

if [ "${1:-}" = pick ]; then
	shift
	for c in "$@"; do
		if ! git cherry-pick -x "$c"; then
			# Only modify/delete conflicts of a pom.xml the fork deleted are resolved here: the POM change goes
			# into build/model.toml through import-pom, and the POM stays deleted. Any other conflict stops the pick.
			unmerged="$(git diff --name-only --diff-filter=U)"
			! grep -qvE '(^|/)pom\.xml$' <<< "$unmerged" || exit 1
			for p in $unmerged; do
				[ -z "$(git ls-files -u -- "$p" | awk '$3 == 2')" ] || exit 1
				theirs="$(git ls-files -u -- "$p" | awk '$3 == 3 { print $2 }')"
				git rm -q -- "$p"
				${BUILDGEN:-bazel run --config=ci //tools/buildgen --} import-pom "$p" "$theirs" ||
					echo "upstream-intake: import-pom refused the upstream change to $p in $c; upstream_pom_sync fails until the model maps it" >&2
			done
			git add -A
			# A pick that is empty once the POMs stay deleted cannot continue. Commit it with the -x line that git adds.
			git -c core.editor=true cherry-pick --continue 2> /dev/null || {
				git -c core.editor=true commit -q --allow-empty -C "$c" --no-edit
				git commit -q --amend --allow-empty -F - <<< "$(git show -s --format=%B HEAD)

(cherry picked from commit $c)"
			}
		fi
		message="$(git show -s --format=%B HEAD)"
		stripped="$(sed -E '/^claude-session:/Id; s#(https?://)?claude\.ai/code/session_[A-Za-z0-9]+##Ig' <<< "$message")"
		[ "$stripped" = "$message" ] || git commit -q --amend -F - <<< "$stripped"
	done
	exit 0
fi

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
