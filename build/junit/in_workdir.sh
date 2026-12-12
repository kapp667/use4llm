#!/usr/bin/env bash
# Runs a JUnit test binary in a folder of the runfiles: in_workdir.sh <folder> <fixed|writable> <binary> <class>.
# The folder is relative to the runfiles root. With `writable` the test runs in a copy of the folder under
# $TEST_TMPDIR, so that it may write next to its inputs. The binary is a runfiles path, as the test's args give it.
set -euo pipefail

dir="$1"
mode="$2"
bin="$TEST_SRCDIR/$3"
shift 3

# The env values name $TEST_TMPDIR and $DOWNLOAD_* as the sysprops do, and the test sees them only once expanded.
while IFS= read -r line; do
  case "$line" in
    [A-Za-z_]*=*'$TEST_'* | [A-Za-z_]*=*'$DOWNLOAD_'*)
      name="${line%%=*}"
      value="${line#*=}"
      export "$name=$(eval "printf '%s' \"$value\"")"
      ;;
  esac
done < <(env)

if [ "$mode" = writable ]; then
  work="$TEST_TMPDIR/workdir"
  mkdir -p "$work"
  cp -RL "$TEST_SRCDIR/_main/$dir/." "$work/"
  cd "$work"
else
  cd "$TEST_SRCDIR/_main/$dir"
fi
exec "$bin" "$@"
