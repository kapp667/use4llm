# shellcheck shell=bash
# Sourced by every journey. Checks out the committed HEAD of this checkout in a detached worktree under
# $VERIFY_ORCH_ROOT/tree, resets it, and runs Bazel there with one output base under $VERIFY_ORCH_ROOT/ob.
# A journey plants its fault in that worktree only. $VERIFY_ORCH_FLAGS goes after the command, for example
# "--disk_cache=<dir>" to share action results with another output base.
set -uo pipefail
src="$(git -C "$(dirname "${BASH_SOURCE[0]}")" rev-parse --show-toplevel)" || exit 2
ROOT="${VERIFY_ORCH_ROOT:-${TMPDIR:-/tmp}/verify-build-orchestration}"
TREE="$ROOT/tree"
if [ -n "$(git -C "$src" status --porcelain --untracked-files=no)" ]; then
	echo "SETUP: commit the change under test first" >&2
	exit 2
fi
mkdir -p "$ROOT"
# The worktree holds one plant at a time, so one journey runs per root.
exec 9>"$ROOT/lock"
flock -n 9 || { echo "SETUP: another journey runs on $ROOT" >&2; exit 2; }
if [ -e "$TREE/.git" ]; then
	git -C "$TREE" checkout -q --detach "$(git -C "$src" rev-parse HEAD)" || exit 2
else
	git -C "$src" worktree add -q --detach "$TREE" HEAD || exit 2
fi
restore() { git -C "$TREE" checkout -q -- . && git -C "$TREE" clean -fdq; }
restore
# The Bazel server outlives the journey, so it starts without descriptor 9: a server that inherits it keeps the lock.
# shellcheck disable=SC2086 # VERIFY_ORCH_FLAGS holds several flags
bz() { local cmd="$1"; shift; (cd "$TREE" && bazel --output_base="$ROOT/ob" "$cmd" ${VERIFY_ORCH_FLAGS:-} "$@") 9>&-; }
pass() { echo "PASS: $1"; exit 0; }
fail() { echo "FAIL: $*"; exit 1; }
