#!/usr/bin/env bash
# Journeys rerun-scope and wait-per-change. Bazel keys a test action on its runfiles, so a test reruns when a file in
# its runfiles changes. For each row of rerun-scope.tsv, the tests whose runfiles hold the probe must match the row's
# allowed pattern (rerun-scope), and none of them may have run longer than WAIT_S seconds in the given CI job log
# (wait-per-change). Each journey first checks that its planted fault fails, then judges the clean tree.
# Usage: reruns.sh scope
#        reruns.sh wait <CI job log>   the log of a `bazel test` step, such as the Full job's
. "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
table="$(dirname "${BASH_SOURCE[0]}")/rerun-scope.tsv"
WAIT_S=300
dump="$ROOT/runfiles.txt"
# One line per test and runfile: "<label> <runfiles path>".
runfiles() {
	bz cquery --noshow_progress 'tests(//...)' --output=starlark \
		--starlark:expr='"\n".join([str(target.label) + " " + f.short_path for f in providers(target)["DefaultInfo"].default_runfiles.files.to_list()])' \
		2>/dev/null >"$dump.tmp" || return 1
	sed 's/^@@//' "$dump.tmp" >"$dump"
}
# Prints "<change>: <test>" for each test that a probe reaches. $1 is "all" or "extra" (not allowed by the row).
reached() {
	grep -v '^#' "$table" | tail -n +2 | while IFS=$'\t' read -r probe allowed change; do
		awk -v re="$probe" '$2 ~ re {print $1}' "$dump" | sort -u | while read -r t; do
			[ "$1" = extra ] && grep -Eq "$allowed" <<<"$t" && continue
			echo "$change: $t"
		done
	done
}
# "<label> <seconds>" for each test result line of a CI log.
durations() { sed -nE 's#.*(//[^ ]+) +(\(cached\) +)?(PASSED|FAILED|TIMEOUT|FLAKY)[^/]* in ([0-9.]+)s.*#\1 \4#p' "$1" | sort -u; }
# Prints "<change>: <test> ran <s> s" for each reached test that ran longer than WAIT_S in the log $1.
slow() {
	declare -A d
	local t s line
	while read -r t s; do d[$t]=$s; done < <(durations "$1")
	reached all | while read -r line; do
		t="${line##*: }"
		[ -n "${d[$t]:-}" ] && awk -v s="${d[$t]}" -v w="$WAIT_S" 'BEGIN{exit !(s > w)}' && echo "$line ran ${d[$t]} s"
	done
}
case "${1:-}" in
scope)
	# The fault: a new test that reads use_home, the home that holds every plugin jar.
	printf 'sh_test(\n    name = "planted_rerun_test",\n    srcs = ["planted_rerun_test.sh"],\n    data = ["//use-assembly:use_home"],\n)\n' >>"$TREE/use-gui/BUILD.bazel"
	touch "$TREE/use-gui/planted_rerun_test.sh"
	runfiles || { restore; fail "the cquery failed on the planted tree"; }
	restore
	grep -q ': //use-gui:planted_rerun_test$' <<<"$(reached extra)" || fail "the planted test that reads use_home was not found"
	echo "planted fault caught: //use-gui:planted_rerun_test"
	runfiles || fail "the cquery failed on the clean tree"
	out="$(reached extra)"
	[ -z "$out" ] || fail "a change reruns these tests, and no row of rerun-scope.tsv allows them:"$'\n'"$out"
	pass "rerun-scope"
	;;
wait)
	[ -r "${2:-}" ] || { echo "SETUP: give the log of a CI test step" >&2; exit 2; }
	runfiles || fail "the cquery failed on the clean tree"
	# The fault: the first reached test takes WAIT_S + 1 seconds.
	t="$(reached all | head -1)"
	t="${t##*: }"
	{ grep -vF "$t " "$2"; echo "$t PASSED in $((WAIT_S + 1)).0s"; } >"$ROOT/planted.log"
	grep -q ": $t ran $((WAIT_S + 1)).0 s$" <<<"$(slow "$ROOT/planted.log")" || fail "the planted duration of $t was not found"
	echo "planted fault caught: $t at $((WAIT_S + 1)) s"
	out="$(slow "$2")"
	[ -z "$out" ] || fail "a change to one file waits more than $WAIT_S s for these tests:"$'\n'"$out"
	pass "wait-per-change"
	;;
*) sed -n '6,7p' "$0" >&2; exit 2 ;;
esac
