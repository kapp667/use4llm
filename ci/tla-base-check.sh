#!/usr/bin/env bash
# Refuse a TLA+ unit that does not start from TLA+. TLA+ is the main branch of the prototype; it
# stays up to date with develop by merging develop into it, and every unit branches from a fresh
# origin/TLA+. Usage: ci/tla-base-check.sh <range>   (A..B reads the commits after A up to B)
# Fails, one line per problem, when:
#   a. origin/develop is not an ancestor of the end of the range (TLA+ is behind develop);
#   b. a merge in the range merges a unit branch (its second parent is not in develop) whose
#      fork point with the first parent is in develop (the unit was cut from develop).
# Needs origin/develop and enough history; it does not use the network.
set -euo pipefail
# A Bazel binary has a runfiles tree next to it (https://bazel.build/versions/8.4.2/extending/rules#runfiles_location); a call by path has none.
if [ -z "${BUILD_WORKSPACE_DIRECTORY:-}" ] && [ -d "$0.runfiles" ]; then echo "${0##*/}: run me with bazel run" >&2; exit 2; fi

# bazel run starts in the runfiles: BUILD_WORKSPACE_DIRECTORY names the checkout (https://bazel.build/versions/8.4.2/docs/user-manual#run).
cd "${BUILD_WORKSPACE_DIRECTORY:-.}" || exit 2
range="${1:?usage: tla-base-check.sh <range>}"
dev=origin/develop
end="${range##*..}"
end="${end:-HEAD}"
problems=0

git rev-parse --verify -q "$dev^{commit}" > /dev/null || {
	echo "tla-base-check: $dev not found, fetch it first" >&2
	exit 2
}

if ! git merge-base --is-ancestor "$dev" "$end"; then
	echo "tla-base-check: rule a: $dev is not merged into $end (TLA+ is behind develop)"
	problems=1
fi

while read -r m p1 p2 _; do
	[ -n "${p2:-}" ] || continue
	git merge-base --is-ancestor "$p2" "$dev" && continue
	base=$(git merge-base "$p1" "$p2" || true)
	if [ -n "$base" ] && git merge-base --is-ancestor "$base" "$dev"; then
		echo "tla-base-check: rule b: merge ${m:0:12} merges a unit branched from develop (${base:0:12}); branch units from origin/TLA+"
		problems=1
	fi
done < <(git rev-list --merges --parents "$range")

[ "$problems" -eq 0 ] || exit 1
echo "TLA BASE OK"
