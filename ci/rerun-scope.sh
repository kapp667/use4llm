#!/usr/bin/env bash
# Checks what each class of one-line change may rerun (issue #261). For each row of ci/rerun-scope.tsv, Bazel names the
# tests that the row's file reaches, and each one must match the row's ERE. A test_suite reruns nothing of its own, so
# the query leaves suites out. A file that no target declares reaches no test.
# Usage: ci/rerun-scope.sh [--list] [bazel query flags]   (for example --config=ci)
#        --list prints "<class>: <test>" for every test that a row reaches, and checks nothing.
# Exits 1 and names each test that its row does not allow, or each row whose query fails.
set -uo pipefail
root="$(git rev-parse --show-toplevel)" || exit 2
list=""
[ "${1:-}" = --list ] && { list=1; shift; }
status=0
while IFS=$'\t' read -r file allowed class; do
	case "$file" in file | '#'* | '') continue ;; esac
	if [ ! -e "$root/$file" ]; then
		echo "rerun-scope: $file, the file of row '$class', is missing"
		status=1
		continue
	fi
	if ! out="$(cd "$root" && bazel query "$@" --noshow_progress \
		"tests(rdeps(//..., set($file)) except kind(test_suite, //...))" 2>&1)"; then
		if ! grep -q "however, a source file of this name exists" <<<"$out"; then
			tail -n 3 <<<"$out"
			echo "rerun-scope: the query of $file failed"
			status=1
			continue
		fi
		out=""
	fi
	while read -r test; do
		if [ -n "$list" ]; then
			echo "$class: $test"
		elif ! grep -Eq "$allowed" <<<"$test"; then
			echo "rerun-scope: a change to $file ($class) reruns $test, which its row does not allow"
			status=1
		fi
	done < <(grep '^//' <<<"$out")
done <"$root/ci/rerun-scope.tsv"
[ -n "$list" ] || [ "$status" -ne 0 ] || echo "rerun-scope: every class reruns only what its row allows"
exit "$status"
