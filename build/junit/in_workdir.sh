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

# The JDK and the Python interpreter of the build come first on PATH (B2). A suite starts `java` and `python3` by
# name, and the test PATH of the CI container holds neither. JUNIT_TOOLS names a runfiles file with one folder per line.
while IFS= read -r tool_dir; do
  if [ -n "$tool_dir" ]; then
    PATH="$TEST_SRCDIR/$tool_dir:$PATH"
  fi
done < "$TEST_SRCDIR/${JUNIT_TOOLS:?JUNIT_TOOLS is set by junit5_test}"
export PATH

if [ "$mode" = writable ]; then
  work="$TEST_TMPDIR/workdir"
  mkdir -p "$work"
  cp -RL "$TEST_SRCDIR/_main/$dir/." "$work/"
  cd "$work"
else
  cd "$TEST_SRCDIR/_main/$dir"
fi
exec "$bin" "$@"
