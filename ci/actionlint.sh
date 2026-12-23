#!/usr/bin/env bash
# Runs the pinned actionlint on every workflow, the one that a user copies from the TLA+ guide included.
# actionlint checks the run: scripts with the pinned shellcheck, which is on PATH. Bazel runs this as
# //ci:actionlint_test. ACTIONLINT and SHELLCHECK are runfiles paths.
set -euo pipefail
cd "$TEST_SRCDIR/_main"
mkdir -p "$TEST_TMPDIR/bin"
ln -sf "$TEST_SRCDIR/$SHELLCHECK" "$TEST_TMPDIR/bin/shellcheck"
PATH="$TEST_TMPDIR/bin:$PATH" "$TEST_SRCDIR/$ACTIONLINT" -no-color .github/workflows/*.yml \
	plugins/docs/tla-plugin-in-ci/example/.github/workflows/check-models.yml
