#!/usr/bin/env bash
# Usage: trace-step.sh <name> <command...>: runs the command from runs/<name>/ under bash xtrace and strace,
# writes runs/<name>.log, runs/<name>.strace, and prints "<name> <exit> <seconds>".
set -u
top="${CI_MAP_WORK:?set CI_MAP_WORK to a folder named ci-map outside the repository}/tla"; name=$1; shift
mkdir -p "$top/runs/$name"; cd "$top/runs/$name"
s=$EPOCHREALTIME
env SHELLOPTS=xtrace PS4='+ $EPOCHREALTIME ${BASH_SOURCE}:${LINENO} ' strace -f -qq -e trace=execve,openat -e status=successful \
  -o "|grep -E 'execve\(|/ci-map/tla/(wt|runs)/[^\"]*\", O_(WR|RDWR|CREAT)|/ci-map/tla/wt/[^\"]*\.(sh|py|tla|cfg|use|tsv|md|java|cmd|jar)\"' > $top/runs/$name.strace" \
  "$@" >"$top/runs/$name.log" 2>&1
rc=$?
echo "$name $rc $(echo "$EPOCHREALTIME - $s" | bc)"
