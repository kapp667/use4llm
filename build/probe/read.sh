#!/usr/bin/env bash
# Reads two tracked files by absolute path: undeclared.txt, which no target declares, and
# declared.txt, which is in this test's data. The source root is PROBE_SOURCE_ROOT when CI sets it,
# else the directory that the declared file's runfiles link resolves to. Passes iff the undeclared
# read fails with "No such file" and the declared read succeeds.
set -u
declared="$TEST_SRCDIR/_main/build/probe/declared.txt"
src=$(readlink -f "$declared")
root=${PROBE_SOURCE_ROOT:-${src%/build/probe/declared.txt}}
echo "source root seen by the test: $root"
if out=$(cat "$root/build/probe/undeclared.txt" 2>&1); then
	echo "FAIL: the undeclared read succeeded"
	exit 1
fi
grep -q "No such file" <<<"$out" || { echo "FAIL: the undeclared read failed otherwise: $out"; exit 1; }
cat "$declared" >/dev/null || { echo "FAIL: the declared read failed"; exit 1; }
echo "PASS: the undeclared read failed with No such file, the declared read succeeded"
