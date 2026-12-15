#!/usr/bin/env bash
# Runs build.junit.Runner on a class of four passing cases and checks the two things the test encyclopedia asks of a
# runner (https://bazel.build/versions/8.4.2/reference/test-encyclopedia): TESTBRIDGE_TEST_ONLY selects cases, and
# with TEST_TOTAL_SHARDS the runner touches TEST_SHARD_STATUS_FILE and each case runs in exactly one shard.
# Usage: runner_test.sh <runner binary, a runfiles path>
set -uo pipefail
bin="$TEST_SRCDIR/$1"
cls=build.junit.fixture.Cases
work="$TEST_TMPDIR/runner_test"
mkdir -p "$work"
fails=0
fail() { echo "FAIL: $*"; fails=$((fails + 1)); }

# run <command>...: runs the runner under those variables; sets $status, $log and $cases (the sorted case names).
run() {
	rm -f "$work/test.xml"
	log="$(env -u TESTBRIDGE_TEST_ONLY -u TEST_TOTAL_SHARDS -u TEST_SHARD_INDEX -u TEST_SHARD_STATUS_FILE \
		XML_OUTPUT_FILE="$work/test.xml" "$@" "$bin" "$cls" 2>&1)"
	status=$?
	cases="$(grep -o '<testcase name="[^"]*"' "$work/test.xml" 2>/dev/null | sort)"
}
count() { grep -c . <<<"$1" || true; }

run env
[ "$status" = 0 ] || fail "the unfiltered run exited $status: $log"
all="$cases"
[ "$(count "$all")" = 4 ] || fail "the unfiltered run ran $(count "$all") cases, expected 4"

run env TESTBRIDGE_TEST_ONLY="$cls#beta"
[ "$status" = 0 ] || fail "the filtered run exited $status: $log"
[ "$(count "$cases")" = 1 ] && grep -q 'beta' <<<"$cases" || fail "the filter $cls#beta ran: $cases"

run env TESTBRIDGE_TEST_ONLY="$cls#nothing"
[ "$status" != 0 ] || fail "a filter that matches no case passed"

merged=""
for i in 0 1; do
	rm -f "$work/status"
	run env TEST_TOTAL_SHARDS=2 TEST_SHARD_INDEX=$i TEST_SHARD_STATUS_FILE="$work/status"
	[ "$status" = 0 ] || fail "shard $i exited $status: $log"
	[ -e "$work/status" ] || fail "shard $i did not touch TEST_SHARD_STATUS_FILE"
	merged+="$cases"$'\n'
done
[ "$(grep . <<<"$merged" | sort)" = "$all" ] || fail "the two shards ran [$(tr '\n' ' ' <<<"$merged")], expected the four cases once each"

[ "$fails" = 0 ] || exit 1
echo "PASS: the runner filters and shards"
