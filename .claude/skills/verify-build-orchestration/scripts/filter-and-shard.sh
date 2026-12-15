#!/usr/bin/env bash
# Journey filter-and-shard. --test_filter reaches the JUnit runner through TESTBRIDGE_TEST_ONLY and runs only the
# matching case, and two forced shards run every case once between them. The target is
# //plugins/TlaPlugin:it_SpecWriterTest, five cases in about two seconds.
# Usage: filter-and-shard.sh
. "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
t=//plugins/TlaPlugin:it_SpecWriterTest
one='org.tzi.use.tla.store.SpecWriterTest#S6_anOutputPathThatIsAFileIsRefusedAsUnwritable'
logs="$(bz info bazel-testlogs 2>/dev/null)/plugins/TlaPlugin/it_SpecWriterTest"
cases() { grep -o '<testcase name="[^"]*" classname="[^"]*"' "$@" 2>/dev/null | sed 's/^[^:]*://' | sort; }
bz test --nocache_test_results "$t" >/dev/null 2>&1 || fail "$t fails unfiltered"
all="$(cases "$logs/test.xml")"
n="$(grep -c . <<<"$all")"
[ "$n" -ge 2 ] || fail "$t has $n cases; the journey needs two or more"
bad=()
bz test --nocache_test_results --test_filter="$one" "$t" >/dev/null 2>&1 || bad+=("the filtered run failed")
m="$(cases "$logs/test.xml" | grep -c .)"
[ "$m" = 1 ] || bad+=("--test_filter ran $m of $n cases, expected 1")
out="$(bz test --nocache_test_results --test_sharding_strategy=forced=2 --test_output=errors "$t" 2>&1)" ||
	bad+=("two forced shards failed: $(grep -m1 -iE 'shard' <<<"$out")")
sharded="$(cases "$logs"/shard_*_of_2/test.xml)"
[ "$sharded" = "$all" ] || bad+=("the two shards ran $(grep -c . <<<"$sharded") cases, expected the $n cases once each")
[ "${#bad[@]}" = 0 ] || fail "$(printf '%s; ' "${bad[@]}")"
pass "filter-and-shard"
