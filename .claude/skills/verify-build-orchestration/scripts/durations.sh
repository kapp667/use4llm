#!/usr/bin/env bash
# Journey size-fits-ci. A test's timeout must fit the time it took in CI: it must not time out, must not use more
# than MARGIN percent of its timeout (under load it would time out and give a false red), and must not fit the next
# smaller timeout with the same margin (a longer timeout lets a hung test run longer). Timeouts are those of
# https://bazel.build/versions/8.4.2/reference/test-encyclopedia. The lower bounds that Bazel's
# --test_verbose_timeout_warnings uses sit below the margin of the next smaller timeout, so a test that runs between
# them, such as 250 s, would have no size that both rules accept; the margin decides. The fault sizes the probe
# //build/probe:undeclared_read_test, which runs in under a second, "enormous".
# Usage: durations.sh <CI job log>   the log of a `bazel test` step, such as the Full job's
. "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
MARGIN=80
[ -r "${1:-}" ] || { echo "SETUP: give the log of a CI test step" >&2; exit 2; }
# "<label> <timeout s> <next smaller timeout s>" for every test of the tree.
timeouts() {
	local t
	for t in short:60:0 moderate:300:60 long:900:300 eternal:3600:900; do
		bz query --noshow_progress "attr(timeout, '^${t%%:*}\$', tests(//...))" 2>/dev/null |
			awk -v s="${t#*:}" '{split(s, b, ":"); print $1, b[1], b[2]}'
	done
}
# Prints one line per test whose longest CI time does not fit its timeout. $1 is the timeouts table, $2 the log.
misfits() {
	sed -nE 's#.*(//[^ ]+) +(\(cached\) +)?(PASSED|FAILED|TIMEOUT|FLAKY)[^/]* in ([0-9.]+)s.*#\1 \3 \4#p' "$2" | sort -k1,1 -k3,3nr | awk '!seen[$1]++' |
		awk -v m="$MARGIN" 'NR == FNR {to[$1] = $2; lo[$1] = $3; next}
			!($1 in to) {next}
			$2 == "TIMEOUT" && $3 >= to[$1] {print 1, $1 ": timed out at " $3 " s, timeout " to[$1] " s"; next}
			$3 > to[$1] * m / 100 {print 1, $1 ": ran " $3 " s, above " m "% of its " to[$1] " s timeout"; next}
			lo[$1] > 0 && $3 <= lo[$1] * m / 100 {print 2, $1 ": ran " $3 " s, which fits the smaller " lo[$1] " s timeout with the margin"}' "$1" - |
		sort -s -k1,1n | cut -d' ' -f2-
}
sed -i 's/name = "undeclared_read_test",/&\n    size = "enormous",/' "$TREE/build/probe/BUILD.bazel"
timeouts >"$ROOT/timeouts.txt"
restore
grep -q '^//build/probe:undeclared_read_test: ran .* which fits the smaller 900 s timeout' <<<"$(misfits "$ROOT/timeouts.txt" "$1")" ||
	fail "the probe sized enormous was not found (is it in the log?)"
echo "planted fault caught: //build/probe:undeclared_read_test sized enormous"
timeouts >"$ROOT/timeouts.txt"
[ -s "$ROOT/timeouts.txt" ] || fail "the query of the timeouts failed"
# The probe keeps no size of its own: the journeys plant one.
out="$(misfits "$ROOT/timeouts.txt" "$1" | grep -v "^//build/probe:")"
[ -z "$out" ] || fail "tests whose CI time does not fit their timeout:"$'\n'"$out"
pass "size-fits-ci"
