# Sourced by the experiment scripts. Run them from the repository root.
#   BAZEL     the Bazel or Bazelisk binary (default: bazel)
#   OUT_ROOT  the warm output root (default: $PWD/../p13-bazel-out)
#   FRESH     a folder for the output roots of the cold builds (default: $PWD/../p13-bazel-fresh)
set -uo pipefail
BAZEL=${BAZEL:-bazel}
OUT_ROOT=${OUT_ROOT:-$PWD/../p13-bazel-out}
FRESH=${FRESH:-$PWD/../p13-bazel-fresh}
#   REPO_CACHE the repository cache, shared by every output root: downloads keyed by sha256, no build outputs
#             (default: the warm root's cache)
REPO_CACHE=${REPO_CACHE:-$OUT_ROOT/cache/repos}
bz() {
	local root=$1 cmd=$2; shift 2
	case $cmd in
	build | test) "$BAZEL" --output_user_root="$root" "$cmd" --repository_cache="$REPO_CACHE" "$@" ;;
	*) "$BAZEL" --output_user_root="$root" "$cmd" "$@" ;;
	esac
}
# Prints the lines that matter from a Bazel log: processes and strategies, test verdicts, elapsed time.
digest() { grep -E '^INFO: [0-9]+ process|^INFO: Elapsed|^INFO: Build completed|PASSED|FAILED|NO STATUS|cached\)|^Executed|ERROR' "$1" | grep -v '^WARNING'; }
step() { echo; echo "=== $(date -u +%H:%M:%SZ) $*"; }
