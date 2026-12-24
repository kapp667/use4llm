#!/usr/bin/env bash
# Claim: a gate of the build fails on its cheapest planted fault and passes without it.
# Usage: planted-fault.sh <fault.patch> <expected-output regex> -- <build command...>
# Runs on: a `git archive` export of HEAD of the repository in the current folder. The build
#   command runs in that export, so it works for Maven today and for Bazel at W7.
# Pass predicate: with the patch applied, the build command exits non-zero and its output matches
#   the regex; then, on a fresh export without the patch, the same command exits 0. Exit 0 on
#   pass, 1 on fail, 2 on a usage or setup error.
# Broken variant: a build command that does not run the gate. The fault build exits 0, and the
#   check prints FAIL without running the clean build.
set -u
[ $# -ge 4 ] && [ "$3" = "--" ] || { echo "usage: $0 <fault.patch> <regex> -- <cmd...>" >&2; exit 2; }
patch=$(realpath "$1"); regex=$2; shift 3
repo=$(git rev-parse --show-toplevel) || exit 2
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
export_head() { rm -rf "$work/src" && mkdir "$work/src" && git -C "$repo" archive HEAD | tar -x -C "$work/src"; }
export_head || exit 2
git -C "$work/src" apply "$patch" 2>/dev/null || (cd "$work/src" && patch -p1 -s <"$patch") || { echo "SETUP: the patch does not apply"; exit 2; }
(cd "$work/src" && "$@") >"$work/fault.log" 2>&1; rc=$?
if [ $rc -eq 0 ]; then echo "FAIL: the build passed with the fault $(basename "$patch")"; exit 1; fi
if ! grep -Eq -- "$regex" "$work/fault.log"; then
	echo "FAIL: the build failed (exit $rc) but no line matches /$regex/"; tail -5 "$work/fault.log"; exit 1
fi
echo "fault: exit $rc, first match: $(grep -Em1 -- "$regex" "$work/fault.log")"
export_head || exit 2
(cd "$work/src" && "$@") >"$work/clean.log" 2>&1; rc=$?
if [ $rc -ne 0 ]; then echo "FAIL: the clean build exits $rc"; tail -5 "$work/clean.log"; exit 1; fi
echo "PASS: the gate rejects $(basename "$patch") and passes without it"
