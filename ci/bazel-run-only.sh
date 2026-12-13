#!/usr/bin/env bash
# The entry of the git-check binaries (//ci:hygiene, //ci:role_split, //ci:tla_base). Usage: bazel-run-only.sh <script> [args...]
# `bazel run` names the checkout in BUILD_WORKSPACE_DIRECTORY (https://bazel.build/versions/8.4.2/docs/user-manual#run) and
# adds the `args` attribute of the target in front of the command line. A binary started any other way has neither, so it
# refuses. The scripts themselves stay callable by path from a checkout.
set -uo pipefail
if [ -z "${BUILD_WORKSPACE_DIRECTORY:-}" ]; then
	echo "$(basename "$0"): run me with bazel run" >&2
	exit 2
fi
script="${1:?script}"; shift
# The script is data of the binary, so it sits in the runfiles tree (https://bazel.build/versions/8.4.2/extending/rules#runfiles).
exec "${RUNFILES_DIR:-$0.runfiles}/_main/ci/$script" "$@"
