#!/usr/bin/env bash
# The two skill sync checks of the `light` job, one after the other: the USE skills, then the TLA+ plugin skills.
# Bazel runs it as //ci:skill_sync, from the checkout that BUILD_WORKSPACE_DIRECTORY names; it reads git history.
set -uo pipefail
# Under bazel run, the two scripts are data of the binary, so they sit in its runfiles tree, not next to it
# (https://bazel.build/versions/8.4.2/extending/rules#runfiles). Called by path from a checkout, they sit next to this file.
here="${RUNFILES_DIR:-${BASH_SOURCE[0]}.runfiles}/_main/ci"
[ -f "$here/verification-sync.sh" ] || here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
status=0
"$here/verification-sync.sh" "$@" || status=1
"$here/plugin-skill-sync.sh" "$@" || status=1
exit "$status"
