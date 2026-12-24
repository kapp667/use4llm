#!/usr/bin/env bash
# Claim (finish predicate point 5, condition 4): an action that reads a source file it does not
#   declare fails, also when it reads the file through its absolute path.
# Usage: undeclared-read.sh [bazel flags...]   (from the repository root of the Bazel build)
# Runs on: the production Bazel build, with the flags of `.bazelrc` (CI passes its own config).
# Pass predicate: a test target, kept in the build for this purpose, that reads
#   `$PWD/<a tracked file no target declares>` by absolute path fails with "No such file", and the
#   same target passes when the file is declared in its `data`. Exit 0 on pass, 1 on fail.
# Broken variant: `.bazelrc` without the hermetic sandbox flags; the read succeeds.
# Cannot run before W7: it needs the production build. Target names are set by W4.
set -u
target=${UNDECLARED_READ_TARGET:?set UNDECLARED_READ_TARGET to the read-probe test target}
out=$(bazel test "$@" --test_output=all --nocache_test_results "$target" 2>&1); rc=$?
if [ $rc -ne 0 ] && grep -q "No such file" <<<"$out"; then echo "PASS: the undeclared read failed"; exit 0; fi
echo "FAIL: the undeclared read did not fail as expected (exit $rc)"; exit 1
