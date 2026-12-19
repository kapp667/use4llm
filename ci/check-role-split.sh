#!/usr/bin/env bash
# Enforce the role split of use-mode: one agent never writes both the tests and the code of a change.
# For each non-merge commit in <base>..<head>, fail when it changes both
#   production code (*/src/main/**) and tests (*/src/test/**, */src/it/**).
# A path with a fixtures/ directory component (generator test data, such as
#   tools/buildgen/fixtures/<case>/src/main/**) counts as neither; a folder that merely ends in
#   "fixtures" (not-fixtures/) still counts.
# A commit may carry the trailer
#   Role-split-exception: <reason>; expires YYYY-MM-DD; approved-by: <owner login>
# which is honoured only while today (UTC) is before the expiry date.
# A commit whose message has a line "(cherry picked from commit X)", as `git cherry-pick -x` writes,
# skips this rule when every such X is an ancestor of upstream: branch $UPSTREAM_BRANCH (default
# main) of $UPSTREAM_URL (default https://github.com/useocl/use), fetched once, only when needed,
# and the commit's `git patch-id --stable` equals that of one X. A pick whose conflicts were
# resolved by hand has another diff, so it needs a Role-split-exception trailer.
# Exits 2 when upstream cannot be fetched: a pick is never skipped unverified.
# Also fail when a commit flips the line endings (CRLF <-> LF) of a file it modifies.
# Commits reachable from the hash in ci/imported-plugins-tip are skipped: they are the imported
# use4llm-plugins history, which predates these rules.
# Usage: ci/check-role-split.sh [base] [head]   (defaults: origin/develop and HEAD)
# Prints one PASS or FAIL line per commit, then ROLE SPLIT OK, or exits 1.
set -uo pipefail
# A Bazel binary has a runfiles tree next to it (https://bazel.build/versions/8.4.2/extending/rules#runfiles_location); a call by path has none.
if [ -z "${BUILD_WORKSPACE_DIRECTORY:-}" ] && [ -d "$0.runfiles" ]; then echo "${0##*/}: run me with bazel run" >&2; exit 2; fi

case "${1:-}" in -h|--help) sed -n '2,21p' "$0"; exit 0 ;; esac
base="${1:-origin/develop}"; head="${2:-HEAD}"
cd "${BUILD_WORKSPACE_DIRECTORY:-$(dirname "${BASH_SOURCE[0]}")/..}" || exit 2
git rev-parse --verify -q "$base^{commit}" >/dev/null || { echo "unknown base: $base" >&2; exit 2; }
git rev-parse --verify -q "$head^{commit}" >/dev/null || { echo "unknown head: $head" >&2; exit 2; }
tip="$(tr -d '[:space:]' < ci/imported-plugins-tip 2>/dev/null || true)"
[ -z "$tip" ] || git rev-parse --verify -q "$tip^{commit}" >/dev/null || { echo "ci/imported-plugins-tip: $tip is not a commit" >&2; exit 2; }

prod_re='(^|/)src/main/'
test_re='(^|/)src/(test|it)/'
fixture_re='(^|/)fixtures/'
today="$(date -u +%F)"
bad=0
upstream_url="${UPSTREAM_URL:-https://github.com/useocl/use}"
upstream_branch="${UPSTREAM_BRANCH:-main}"
upstream_tip=

# Sets picked to the upstream commits that the "(cherry picked from commit X)" lines of commit $1
# name, and verified to 1 when there is at least one, each is an ancestor of upstream, and the
# patch-id of $1 equals that of one of them.
upstream_pick() {
	picked="$(git show -s --format=%B "$1" | sed -nE 's/^\(cherry picked from commit ([0-9a-f]{40})\)$/\1/p')"
	verified=0
	[ -n "$picked" ] || return 0
	if [ -z "$upstream_tip" ]; then
		if ! git fetch -q --no-tags "$upstream_url" "$upstream_branch" || ! upstream_tip="$(git rev-parse --verify -q FETCH_HEAD)"; then
			echo "cannot fetch $upstream_url $upstream_branch to verify the upstream pick $(git rev-parse --short "$1")" >&2
			exit 2
		fi
	fi
	local x own same=0
	own="$(patch_id "$1")"
	for x in $picked; do
		git merge-base --is-ancestor "$x" "$upstream_tip" 2>/dev/null || return 0
		[ -n "$own" ] && [ "$own" = "$(patch_id "$x")" ] && same=1
	done
	verified=$same
}
patch_id() { git show --no-color --format= "$1" | git patch-id --stable | cut -d' ' -f1; }

cr_count() { git cat-file blob "$1" | tr -cd '\r' | wc -c; }
is_binary() { [ "$(git cat-file blob "$1" | wc -c)" != "$(git cat-file blob "$1" | tr -d '\000' | wc -c)" ]; }

for c in $(git rev-list --reverse --no-merges "$base..$head" ${tip:+"^$tip"}); do
	short="$(git rev-parse --short "$c")"
	subject="$(git show -s --format=%s "$c")"
	files="$(git diff-tree -r --no-commit-id --name-only --root "$c" | grep -vE "$fixture_re" || true)"
	prod="$(printf '%s\n' "$files" | grep -E "$prod_re" || true)"
	tests="$(printf '%s\n' "$files" | grep -E "$test_re" || true)"
	problems=()

	if [ -n "$prod" ] && [ -n "$tests" ]; then
		exception="$(git show -s --format=%B "$c" | git interpret-trailers --parse | sed -n 's/^Role-split-exception:[[:space:]]*//p' | head -n1)"
		allowed=0
		upstream_pick "$c"
		if [ "$verified" = 1 ]; then
			allowed=1
			subject="$subject (upstream pick: production and test rule skipped)"
		elif [ -n "$picked" ]; then
			problems+=("its \"cherry picked from commit\" line names no ancestor of $upstream_url $upstream_branch with the same patch-id")
		fi
		if [ "$allowed" = 0 ] && [ -n "$exception" ]; then
			expiry="$(printf '%s' "$exception" | sed -nE 's/.*expires[[:space:]]+([0-9]{4}-[0-9]{2}-[0-9]{2}).*/\1/p')"
			approver="$(printf '%s' "$exception" | sed -nE 's/.*approved-by:[[:space:]]*([^[:space:];]+).*/\1/p')"
			if [ -z "$expiry" ] || [ -z "$approver" ]; then
				problems+=("its Role-split-exception trailer is malformed (needs: <reason>; expires YYYY-MM-DD; approved-by: <owner login>)")
			elif [[ ! "$today" < "$expiry" ]]; then
				problems+=("its Role-split-exception trailer expired on $expiry")
			else
				allowed=1
			fi
		fi
		if [ "$allowed" = 0 ]; then
			problems+=("it changes both production code and tests; split it into a test commit by the test writer and a code commit by the implementer (use-mode, One bug, three roles)
    production files:
$(printf '%s\n' "$prod" | sed 's/^/      /')
    test files:
$(printf '%s\n' "$tests" | sed 's/^/      /')")
		fi
	fi

	# Line endings: a modified file whose old and new blobs differ in having CR.
	while read -r _ _ old new status path; do
		[ "$status" = M ] || continue
		is_binary "$old" && continue
		is_binary "$new" && continue
		o="$(cr_count "$old")"; n="$(cr_count "$new")"
		if { [ "$o" -gt 0 ] && [ "$n" -eq 0 ]; } || { [ "$o" -eq 0 ] && [ "$n" -gt 0 ]; }; then
			problems+=("it flips the line endings of $path ($([ "$o" -gt 0 ] && echo CRLF to LF || echo LF to CRLF))")
		fi
	done < <(git diff-tree -r --no-commit-id --no-abbrev "$c")

	if [ "${#problems[@]}" -eq 0 ]; then
		echo "PASS $short $subject"
	else
		bad=1
		echo "FAIL $short $subject"
		for p in "${problems[@]}"; do echo "  $p"; done
	fi
done

[ "$bad" = 0 ] || exit 1
echo "ROLE SPLIT OK"
