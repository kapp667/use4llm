#!/usr/bin/env bash
# Runs the pinned actionlint on every workflow, with the pinned shellcheck on PATH so that it checks the run: scripts.
# Bazel runs it as //ci:actionlint_test. ACTIONLINT and SHELLCHECK are runfiles paths.
set -euo pipefail
cd "$TEST_SRCDIR/_main"
mkdir -p "$TEST_TMPDIR/bin"
ln -sf "$TEST_SRCDIR/$SHELLCHECK" "$TEST_TMPDIR/bin/shellcheck"
PATH="$TEST_TMPDIR/bin:$PATH" "$TEST_SRCDIR/$ACTIONLINT" -no-color .github/workflows/*.yml
