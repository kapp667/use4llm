# Sourced by a script that Bazel runs as a check: puts the JDK and the Python interpreter of the build first on PATH.
# The PATH of the CI container holds neither. JUNIT_TOOLS names a runfiles file with one folder per line (junit.bzl).
while IFS= read -r tool_dir; do
  if [ -n "$tool_dir" ]; then
    PATH="$TEST_SRCDIR/$tool_dir:$PATH"
  fi
done < "$TEST_SRCDIR/$JUNIT_TOOLS"
export PATH
# Some scripts read $HOME, and a Bazel run has none.
export HOME="${HOME:-$TEST_TMPDIR}"
