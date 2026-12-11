#!/usr/bin/env bash
# Claim (finish predicate point 5): a second build with no change runs 0 actions.
# Usage: noop-build.sh [bazel flags...]   (from the repository root of the Bazel build)
# Runs on: the production Bazel build.
# Pass predicate: `bazel build //...` exits 0, then the same command again exits 0 and its
#   summary reports `0 total actions` or `processes: 0`. Exit 0 on pass, 1 on fail.
# Broken variant: an action whose output embeds the build time (a stamped genrule); the second
#   build reruns it.
# Cannot run before W7: it needs the production build.
set -u
bazel build "$@" //... >/dev/null 2>&1 || { echo "FAIL: first build"; exit 1; }
out=$(bazel build "$@" //... 2>&1) || { echo "FAIL: second build"; exit 1; }
n=$(grep -oE '[0-9]+ total action' <<<"$out" | grep -oE '^[0-9]+')
[ "${n:-x}" = 0 ] && { echo "PASS: no-op build ran 0 actions"; exit 0; }
grep -E 'total action|processes' <<<"$out"; echo "FAIL: the no-op build ran actions"; exit 1
