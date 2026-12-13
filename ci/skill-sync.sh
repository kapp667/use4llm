#!/usr/bin/env bash
# The two skill sync checks of the `light` job, one after the other: the USE skills, then the TLA+ plugin skills.
# Bazel runs it as //ci:skill_sync, from the checkout that BUILD_WORKSPACE_DIRECTORY names; it reads git history.
set -uo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
status=0
"$here/verification-sync.sh" "$@" || status=1
"$here/plugin-skill-sync.sh" "$@" || status=1
exit "$status"
