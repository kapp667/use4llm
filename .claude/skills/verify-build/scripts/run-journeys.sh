#!/usr/bin/env bash
# Run journeys of verify-build one after the other on one Bazel output root, then delete that root.
# Usage: run-journeys.sh <log dir> [journey.sh ...]   (no journey named: all of them)
# Each journey's output goes to <log dir>/<journey>.log, and one line per journey to
# <log dir>/summary.txt. Exit 0 when every journey passes, 1 otherwise.
# CHECKOUT and VERIFY_BUILD_ROOT are passed to each journey (see lib.sh).
set -u
[ "$#" -ge 1 ] || { sed -n '2,6p' "$0" >&2; exit 2; }
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
LOGS=$(mkdir -p "$1" && cd "$1" && pwd); shift
ROOT=${VERIFY_BUILD_ROOT:-${TMPDIR:-/tmp}/verify-build}
export VERIFY_BUILD_ROOT=$ROOT
if [ "$#" -eq 0 ]; then
  for f in "$HERE"/*.sh; do
    case "$(basename "$f")" in lib.sh | lib-u2.sh | lib-u3.sh | lib-u4.sh | lib-u5.sh | lib-u6.sh | lib-u7.sh | lib-u8.sh | run-journeys.sh) ;; *) set -- "$@" "$(basename "$f")" ;; esac
  done
fi
fail=0
: > "$LOGS/summary.txt"
for j in "$@"; do
  name=$(basename "$j" .sh)
  start=$SECONDS
  if bash "$HERE/$name.sh" > "$LOGS/$name.log" 2>&1; then r=PASS; else r=FAIL; fail=1; fi
  echo "$r $name $((SECONDS - start))s" | tee -a "$LOGS/summary.txt"
done
rm -rf "$ROOT"  # the journeys shut their servers down; nothing of the run outlives it but the logs
[ "$fail" -eq 0 ] && echo "ALL PASS" || echo "SOME FAIL"
exit "$fail"
