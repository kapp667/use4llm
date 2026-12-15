#!/usr/bin/env bash
# Stops the Bazel server of the journeys' output base and deletes the worktree and $VERIFY_ORCH_ROOT.
# Logs that you wrote outside $VERIFY_ORCH_ROOT stay.
set -uo pipefail
src="$(git -C "$(dirname "${BASH_SOURCE[0]}")" rev-parse --show-toplevel)" || exit 2
ROOT="${VERIFY_ORCH_ROOT:-${TMPDIR:-/tmp}/verify-build-orchestration}"
[ -d "$ROOT/tree" ] && (cd "$ROOT/tree" && bazel --output_base="$ROOT/ob" shutdown)
git -C "$src" worktree remove --force "$ROOT/tree" 2>/dev/null
chmod -R u+w "$ROOT" 2>/dev/null
rm -rf "$ROOT"
git -C "$src" worktree prune
