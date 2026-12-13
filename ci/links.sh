#!/usr/bin/env bash
# lychee --offline reads no URL. It checks every relative link of the docs and the README.
# Bazel runs it as //ci:links_test. LYCHEE is a runfiles path.
set -euo pipefail
cd "$TEST_SRCDIR/_main"
exec "$TEST_SRCDIR/$LYCHEE" --offline --no-progress docs/index.html docs/history.html README.md
