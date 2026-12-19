#!/usr/bin/env bash
# Journey test-size-too-big. With --test_verbose_timeout_warnings, Bazel warns when a test runs outside the range of
# its timeout. The probe //build/probe:undeclared_read_test runs in about a second. Sized "small" (0 to 60 s) it fits,
# and the clean run must print no warning. Sized "large" (300 to 900 s) Bazel must warn.
# Usage: test-timeouts.sh                  the journey
#        test-timeouts.sh <test target>...  the check: runs the targets uncached, prints each duration and each warning,
#                                           and exits 1 when any test warns or times out
. "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
run() { bz test --nocache_test_results --test_verbose_timeout_warnings --test_output=errors --keep_going "$@" 2>&1; }
if [ "$#" -gt 0 ]; then
	out="$(run "$@")"
	grep -E '^//\S+ +(PASSED|FAILED|TIMEOUT)' <<<"$out" | sed -E 's/ +/ /g'
	warn="$(grep -E 'outside of range|TIMEOUT' <<<"$out")"
	[ -z "$warn" ] && { echo "every test fits its timeout"; exit 0; }
	echo "$warn"
	exit 1
fi
size() { sed -i "s/name = \"undeclared_read_test\",/&\n    size = \"$1\",/" "$TREE/build/probe/BUILD.bazel"; }
size small
out="$(PROBE_SOURCE_ROOT="$TREE" run //build/probe:undeclared_read_test)"
restore
grep -q 'outside of range' <<<"$out" && fail "the probe sized small warns: $(grep 'outside of range' <<<"$out")"
grep -q ' PASSED in ' <<<"$out" || fail "the probe sized small did not pass: $out"
size large
out="$(PROBE_SOURCE_ROOT="$TREE" run //build/probe:undeclared_read_test)"
restore
grep -q 'undeclared_read_test: Test execution time .* outside of range for LONG tests' <<<"$out" ||
	fail "no warning for the probe sized large: $out"
pass "test-size-too-big"
