#!/usr/bin/env bash
# Journey no-lost-guarantee. Every defect that CI caught at a base commit, it still catches at HEAD:
# - every planted fault (first column of build/faults/faults.tsv) of the base is still a row at HEAD, and
# - every test of the base is still a test at HEAD, or each of its own source files (`srcs` of the test and of its
#   `<name>_bin` target, which holds the classes of a junit5_test) is still a source of a test at HEAD.
# A test split in several targets keeps its sources, so a split passes. The fault removes //ci:role_split_test and
# the first row of faults.tsv.
# Usage: no-lost-guarantee.sh [base]   the base defaults to the sync commit of the coverage record
. "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
skill="$(dirname "${BASH_SOURCE[0]}")/../SKILL.md"
# shellcheck disable=SC2016 # the backticks are literal
base="${1:-$(sed -n 's/^Sync commit: `\([0-9a-f]*\)`.*/\1/p' "$skill")}"
git -C "$TREE" rev-parse --verify --quiet "$base^{commit}" >/dev/null || { echo "SETUP: no commit $base" >&2; exit 2; }
q() { bz query --noshow_progress "$1" 2>/dev/null | sort -u; }
# Writes the tests and the test sources of the tree to $1.tests and $1.srcs.
scan() {
	q 'tests(//...)' >"$1.tests" || return 1
	q 'kind("source file", labels(srcs, tests(//...) + attr(name, "_bin$", //...)))' >"$1.srcs"
}
# Prints each lost fault row and each lost test with its sources that no test of the head reads.
lost() {
	comm -23 <(git -C "$TREE" show "$base:build/faults/faults.tsv" | cut -f1 | sort -u) <(cut -f1 "$1.faults" | sort -u) |
		sed 's/^/fault row /'
	comm -23 "$ROOT/base.tests" "$1.tests" | while read -r t; do
		s="$(grep "^$t " "$ROOT/base.map" | cut -d' ' -f2 | comm -23 - "$1.srcs" | paste -sd' ' -)"
		[ -n "$s" ] && echo "test $t: no test reads $s"
	done
}
sed -i '/^sh_test($/{N;/name = "role_split_test"/{:a;N;/\n)$/!ba;d}}' "$TREE/ci/BUILD.bazel"
sed -i '2d' "$TREE/build/faults/faults.tsv"
cp "$TREE/build/faults/faults.tsv" "$ROOT/planted.faults"
scan "$ROOT/planted" || { restore; fail "the query failed on the planted tree"; }
restore
cp "$TREE/build/faults/faults.tsv" "$ROOT/head.faults"
scan "$ROOT/head" || fail "the query failed at HEAD"
# The sources of each base test that the planted head lacks, a superset of what the clean head lacks.
git -C "$TREE" checkout -q --detach "$base" || exit 2
q 'tests(//...)' >"$ROOT/base.tests" || fail "the query failed at $base"
: >"$ROOT/base.map"
comm -23 "$ROOT/base.tests" "$ROOT/planted.tests" | while read -r t; do
	q "kind('source file', labels(srcs, $t + attr(name, '^${t##*:}_bin\$', ${t%%:*}:all)))" | sed "s#^#$t #" >>"$ROOT/base.map"
done
git -C "$TREE" checkout -q --detach "$(git -C "$src" rev-parse HEAD)" || exit 2
out="$(lost "$ROOT/planted")"
grep -q '^fault row ' <<<"$out" || fail "the planted loss of a fault row was not found: $out"
grep -q '^test //ci:role_split_test: no test reads //ci:test-check-role-split.sh' <<<"$out" ||
	fail "the planted loss of role_split_test was not found: $out"
echo "planted fault caught: //ci:role_split_test and a fault row removed"
out="$(lost "$ROOT/head")"
[ -z "$out" ] || fail "guarantees of $base that HEAD lost:"$'\n'"$out"
pass "no-lost-guarantee"
