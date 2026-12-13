# shellcheck shell=bash
# Shared by the journeys of verify-build. Source it; do not run it.
# CHECKOUT: the committed checkout under test (default: the checkout that holds this script). Each
# journey works on a clone of its HEAD and deletes the clone on exit, so CHECKOUT is never touched.
# ROOT: one folder for the clone and for Bazel's output root, shared by every journey of a run.
# The clone always sits at $ROOT/tree, so every journey reuses one output base, and the exit trap
# shuts its Bazel server down. A lock refuses a second journey on the same ROOT while one runs.
# `buildgen check` runs `bazel query` in a temporary copy of the tree, which starts one more server
# with its own output base. Bazelisk puts the real `bazel` first on PATH, so a startup line in a
# private HOME puts that output base under ROOT too, and reap stops and deletes it.
set -u
CHECKOUT=${CHECKOUT:-$(git -C "$(dirname "${BASH_SOURCE[0]}")" rev-parse --show-toplevel)}
ROOT=${VERIFY_BUILD_ROOT:-${TMPDIR:-/tmp}/verify-build}
export USE_BAZEL_VERSION=8.4.2
mkdir -p "$ROOT"
exec 9>"$ROOT/lock"
flock -n 9 || { echo "REFUSE: another journey runs on $ROOT" >&2; exit 2; }
WORK=$(mktemp -d "$ROOT/work.XXXXXX")
TREE=$ROOT/tree
OUT=""; RC=0
export BAZELISK_HOME=${BAZELISK_HOME:-$HOME/.cache/bazelisk}  # keep the downloaded Bazel
mkdir -p "$WORK/home"
printf 'startup --output_user_root=%s\n' "$ROOT/bazel" > "$WORK/home/.bazelrc"
export HOME=$WORK/home

bz() { (cd "$TREE" && bazelisk --output_user_root="$ROOT/bazel" "$@"); }
reap() {  # stop and delete the servers that `buildgen check` started in its temporary trees
  local readme base
  for readme in "$ROOT"/bazel/*/README; do
    grep -q '^WORKSPACE: .*/buildgen-check-' "$readme" 2>/dev/null || continue
    base=$(dirname "$readme")
    [ -f "$base/server/server.pid.txt" ] && kill "$(cat "$base/server/server.pid.txt")" 2>/dev/null
    rm -rf "$base"
  done
}
stop_server() { [ -d "$TREE" ] && bz shutdown >/dev/null 2>&1; reap; rm -rf "$TREE"; }
trap 'stop_server; rm -rf "$WORK"' EXIT

die() { echo "FAIL: $1" >&2; printf '%s\n' "$OUT" | tail -25 >&2; exit 1; }
ok() { echo "ok: $1"; }

setup() {
  [ -z "$(git -C "$CHECKOUT" status --porcelain)" ] || { echo "FAIL: $CHECKOUT has uncommitted changes" >&2; exit 1; }
  stop_server  # a server left by a killed run
  git clone -q --local "$CHECKOUT" "$TREE" || exit 1
  git -C "$TREE" config user.name verify-build
  git -C "$TREE" config user.email verify-build
}
run() { OUT=$("$@" 2>&1); RC=$?; }                 # run a command, keep its output and status
commit_fault() { git -C "$TREE" add -A && git -C "$TREE" commit -qm "planted fault" || die "could not commit the fault"; }
restore() { git -C "$TREE" reset -q --hard HEAD~1 || die "could not restore"; }
changed() { [ -n "$(git -C "$TREE" status --porcelain)" ] || die "the fault changed nothing: the file layout differs from this script's"; }
expect_rc() { [ "$RC" -eq "$1" ] || die "$2: expected exit $1, got $RC"; }
expect_text() { printf '%s' "$OUT" | grep -Eq -- "$1" || die "expected output matching: $1"; }
reject_text() { ! printf '%s' "$OUT" | grep -Eq -- "$1" || die "unexpected output matching: $1"; }
check() { run bz run //tools/buildgen -- check; reap; }
lock_of_first_set() { ls "$TREE"/build/m2_*_install.json | head -n 1; }
