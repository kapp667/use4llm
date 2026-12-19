#!/bin/bash
# Lead gate between the test writer and the implementer of a change to USE.
# It applies the spec's tried diff to a scratch copy of the test commit, then runs the use-core
# unit tests and ShellIT there. A failure is a wrong test or a wrong diff, found before an
# implementer is spent on it. Run it under the fork lock.
# Usage: tests-on-tried-diff.sh <fork worktree at the test commit> <tried diff> <scratch dir>
# A change to a plugin sets EXTRA_TARGETS to the plugin targets that the test commit adds or changes; it runs after ShellIT.
set -u
WT=$(readlink -f "$1"); DIFF=$(readlink -f "$2"); OUT=$3
rm -rf "$OUT"; git -C "$WT" worktree add -q --detach "$OUT" HEAD || exit 2
OUT=$(readlink -f "$OUT")
trap 'git -C "$WT" worktree remove --force "$OUT"' EXIT
git -C "$OUT" apply "$DIFF" || { echo "FAIL the tried diff does not apply"; exit 1; }
cd "$OUT"; f=0
bazel test //use-core:unit >"$OUT.unit.log" 2>&1 && echo "PASS use-core unit tests" || { f=1; echo "FAIL use-core unit tests (log $OUT.unit.log)"; }
# A failing ShellIT puts the lines that differ in its message, which --test_output=errors prints.
bazel test //use-gui:it_ShellIT --test_output=errors >"$OUT.it.log" 2>&1 && echo "PASS ShellIT" || { f=1; echo "FAIL ShellIT (log $OUT.it.log)"; grep -A20 'USE output does not match' "$OUT.it.log" | head -40; }
# A plugin unit sets EXTRA_TARGETS to its own targets, for example "//plugins/TlaPlugin:unit //plugins/TlaPlugin:it".
[ -z "${EXTRA_TARGETS:-}" ] || { bazel test $EXTRA_TARGETS --test_output=errors >"$OUT.extra.log" 2>&1 && echo "PASS $EXTRA_TARGETS" || { f=1; echo "FAIL $EXTRA_TARGETS (log $OUT.extra.log)"; grep -m20 -E "FAILED|Error|expected" "$OUT.extra.log"; }; }
[ $f = 0 ] && echo "ALL PASS" || { echo "SOME FAIL"; exit 1; }
