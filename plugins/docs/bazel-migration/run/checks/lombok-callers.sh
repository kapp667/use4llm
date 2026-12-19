#!/usr/bin/env bash
# Claim: a class in another module that calls a member only Lombok generates compiles, as with Maven.
# Usage: lombok-callers.sh <caller.patch> -- <build command...>
#   The patch adds, in a module downstream of use-gui, a class that calls a Lombok getter of
#   use-gui, such as `StyleInfoProvider.getTargetClass()`.
# Runs on: a `git archive` export of HEAD with the patch applied.
# Pass predicate: the build command exits 0. Exit 0 on pass, 1 on fail.
# Broken variant: a Bazel build whose header compiler (Turbine) builds use-gui's interface jar
#   without Lombok. The caller fails with "cannot find symbol".
set -u
[ $# -ge 3 ] && [ "$2" = "--" ] || { echo "usage: $0 <caller.patch> -- <cmd...>" >&2; exit 2; }
patch=$(realpath "$1"); shift 2
repo=$(git rev-parse --show-toplevel) || exit 2
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
git -C "$repo" archive HEAD | tar -x -C "$work" && (cd "$work" && patch -p1 -s <"$patch") || exit 2
(cd "$work" && "$@") >"$work/.log" 2>&1 && { echo "PASS: the Lombok caller compiles"; exit 0; }
grep -m3 "error" "$work/.log"; echo "FAIL: the Lombok caller does not compile"; exit 1
