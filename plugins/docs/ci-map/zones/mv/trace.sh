#!/usr/bin/env bash
# Run one script of the closure under bash -x (inherited by every child bash through SHELLOPTS)
# and strace, from the worktree. Usage: trace.sh <name> <script> [args...]
# Writes runs/<name>.xtrace, runs/<name>.strace and runs/<name>.rc (exit status and seconds).
# strace also traces %process so that actions.py can attribute each file to the command that opened it.
set -u
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
work="${CI_MAP_WORK:?set CI_MAP_WORK to a folder named ci-map outside the repository}/mv"
name="$1"; shift
mkdir -p "$work/runs"
cd "$work/wt" || exit 1
s=$EPOCHREALTIME
env PS4='+ $EPOCHREALTIME ${BASH_SOURCE}:${LINENO} ' SHELLOPTS=xtrace \
  strace -f -ttt -s 1024 -e trace=openat,execve,%process -o "$work/runs/$name.strace" \
  bash -x "$@" >"$work/runs/$name.out" 2>"$work/runs/$name.xtrace"
rc=$?
echo "rc=$rc secs=$(echo "$EPOCHREALTIME - $s" | bc)" >"$work/runs/$name.rc"
cat "$work/runs/$name.rc"
