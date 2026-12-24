#!/usr/bin/env bash
# Journey wait-per-change. ci/rerun-scope.sh names the tests that a one-line change of each class reruns, and CI fails a
# pull request that makes a class rerun more (promise rerun-scope). None of those tests may have run longer than WAIT_S
# seconds in the given CI job log. The journey first checks that its planted fault fails, then judges the clean tree.
# Usage: reruns.sh wait <CI job log>   the log of a `bazel test` step, such as the Full job's
. "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
WAIT_S=300
# ci/rerun-scope.sh calls bazel from PATH, so a wrapper gives it the journey's output base.
mkdir -p "$ROOT/bin"
printf '#!/usr/bin/env bash\nexec %q --output_base=%q "$@"\n' "$(command -v bazel)" "$ROOT/ob" >"$ROOT/bin/bazel"
chmod +x "$ROOT/bin/bazel"
# Prints "<class>: <test>" for each test that a row of ci/rerun-scope.tsv reaches.
# Descriptor 9 is the lock of lib.sh, which the Bazel server must not inherit.
reached() { (cd "$TREE" && PATH="$ROOT/bin:$PATH" ci/rerun-scope.sh --list) 9>&-; }
# "<label> <seconds>" for each test result line of a CI log.
durations() { sed -nE 's#.*(//[^ ]+) +(\(cached\) +)?(PASSED|FAILED|TIMEOUT|FLAKY)[^/]* in ([0-9.]+)s.*#\1 \4#p' "$1" | sort -u; }
# Prints "<class>: <test> ran <s> s" for each reached test that ran longer than WAIT_S in the log $1.
slow() {
	declare -A d
	local t s line
	while read -r t s; do d[$t]=$s; done < <(durations "$1")
	reached | while read -r line; do
		t="${line##*: }"
		[ -n "${d[$t]:-}" ] && awk -v s="${d[$t]}" -v w="$WAIT_S" 'BEGIN{exit !(s > w)}' && echo "$line ran ${d[$t]} s"
	done
}
case "${1:-}" in
wait)
	[ -r "${2:-}" ] || { echo "SETUP: give the log of a CI test step" >&2; exit 2; }
	# The fault: the first reached test takes WAIT_S + 1 seconds.
	t="$(reached | head -1)"
	t="${t##*: }"
	[ -n "$t" ] || fail "ci/rerun-scope.sh --list named no test"
	{ grep -vF "$t " "$2"; echo "$t PASSED in $((WAIT_S + 1)).0s"; } >"$ROOT/planted.log"
	grep -q ": $t ran $((WAIT_S + 1)).0 s$" <<<"$(slow "$ROOT/planted.log")" || fail "the planted duration of $t was not found"
	echo "planted fault caught: $t at $((WAIT_S + 1)) s"
	out="$(slow "$2")"
	[ -z "$out" ] || fail "a change to one file waits more than $WAIT_S s for these tests:"$'\n'"$out"
	pass "wait-per-change"
	;;
*) sed -n 5p "$0" >&2; exit 2 ;;
esac
