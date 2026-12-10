#!/bin/bash
# Lead gate between the test writer and the implementer of a change to USE.
# It applies the spec's tried diff to a scratch copy of the test commit, then runs the use-core
# unit tests and ShellIT there. A failure is a wrong test or a wrong diff, found before an
# implementer is spent on it. Run it under the fork lock.
# Usage: tests-on-tried-diff.sh <fork worktree at the test commit> <tried diff> <scratch dir>
set -u
WT=$(readlink -f "$1"); DIFF=$(readlink -f "$2"); OUT=$3
rm -rf "$OUT"; git -C "$WT" worktree add -q --detach "$OUT" HEAD || exit 2
OUT=$(readlink -f "$OUT")
trap 'git -C "$WT" worktree remove --force "$OUT"' EXIT
git -C "$OUT" apply "$DIFF" || { echo "FAIL the tried diff does not apply"; exit 1; }
cd "$OUT"; f=0
mvn -q -B -o -pl use-core test >"$OUT.unit.log" 2>&1 && echo "PASS use-core unit tests" || { f=1; echo "FAIL use-core unit tests (log $OUT.unit.log)"; }
mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false \
	-Dit.test=ShellIT -DfailIfNoTests=false >"$OUT.it.log" 2>&1 && echo "PASS ShellIT" || { f=1; echo "FAIL ShellIT (log $OUT.it.log)"; }
for a in use-gui/target/test-classes/testfiles/shell/*.actual; do
	[ -e "$a" ] || continue
	e=${a%.actual}.expected
	diff -wq "$e" "$a" >/dev/null && continue
	echo "== ${a##*/}: expected vs actual"; diff -w "$e" "$a" | head -20
done
[ $f = 0 ] && echo "ALL PASS" || { echo "SOME FAIL"; exit 1; }
