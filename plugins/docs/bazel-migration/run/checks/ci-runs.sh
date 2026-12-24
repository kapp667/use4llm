#!/usr/bin/env bash
# Claims (finish predicate point 6, conditions 1 and 4): on one commit, `verdict`, the nightly run
#   and a release dry run are green; the second CI run reports cache hits for the steps check; the
#   undeclared-read probe failed inside CI.
# Usage: ci-runs.sh <owner/repo> <sha> <check-run name>...
# Runs on: the GitHub check runs of that commit, through `gh api`.
# Pass predicate: every named check run exists on the commit and its latest conclusion is
#   `success`. Exit 0 on pass, 1 on fail with each missing or red run.
# Broken variant: a commit of TLA+ whose `verdict` run failed.
# The nightly, release dry run, cache-hit and sandbox check runs exist only after W6, so the
# full form runs at W7. The cache-hit run must print the Bazel line `remote cache hit` or
# `disk cache hit` for the steps check targets; the planted fault is the cache step removed.
set -u
repo=$1 sha=$2; shift 2; bad=0
runs=$(gh api "repos/$repo/commits/$sha/check-runs?per_page=100" --jq '.check_runs[] | [.name, .conclusion] | @tsv') || exit 2
for name in "$@"; do
	c=$(awk -F'\t' -v n="$name" '$1 == n {print $2; exit}' <<<"$runs")
	if [ "$c" = success ]; then echo "ok $name"; else echo "RED $name: ${c:-absent}"; bad=1; fi
done
[ $bad -eq 0 ] && echo PASS || echo FAIL; exit $bad
