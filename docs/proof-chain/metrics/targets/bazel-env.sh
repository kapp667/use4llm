#!/usr/bin/env bash
# Runs a check of this folder with the tools of the build: bazel-env.sh <command> [argument ...]
# Bazel gives USE_HOME, TLA_TOOLS and JUNIT_TOOLS as runfiles paths. The command gets absolute paths and starts in this folder.
set -euo pipefail
. "$TEST_SRCDIR/_main/build/junit/tool_path.sh"
export USE_HOME="$TEST_SRCDIR/$USE_HOME"
[ -z "${TLA_TOOLS:-}" ] || export TLA_TOOLS="$TEST_SRCDIR/$TLA_TOOLS"
# `bazel run` names the checkout, so that `targets.py --write` writes the committed table.
cd "${BUILD_WORKSPACE_DIRECTORY:-$TEST_SRCDIR/_main}/docs/proof-chain/metrics/targets"
exec "$@"
