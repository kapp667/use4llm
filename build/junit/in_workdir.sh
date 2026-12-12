#!/usr/bin/env bash
# Runs a JUnit test binary in a folder of the runfiles: in_workdir.sh <folder> <fixed|writable> <binary> [args].
# The folder is relative to the runfiles root. With `writable` the test runs in a copy of the folder under
# $TEST_TMPDIR, so that it may write next to its inputs.
set -euo pipefail

dir="$1"
mode="$2"
bin="$PWD/$3"
shift 3
if [ "$mode" = writable ]; then
  work="$TEST_TMPDIR/workdir"
  mkdir -p "$work"
  cp -RL "$TEST_SRCDIR/_main/$dir/." "$work/"
  cd "$work"
else
  cd "$TEST_SRCDIR/_main/$dir"
fi
exec "$bin" "$@"
