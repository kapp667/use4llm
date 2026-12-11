#!/usr/bin/env bash
# Claim (finish predicate point 2): the generator, run on the frozen build model, reproduces every
#   generated Bazel file byte for byte.
# Usage: generated-fresh.sh <file listing the generated paths> -- <generator command...>
# Runs on: a `git archive` export of HEAD. The generator runs there, and each listed path is
#   compared with the committed file.
# Pass predicate: the generator exits 0, every listed path exists and equals HEAD's copy, and the
#   generator writes no tracked file outside the list. Exit 0 on pass, 1 on fail with each path.
# Broken variant: one generated BUILD.bazel edited by hand after generation.
# Cannot run before W6: the production generator and its frozen model do not exist yet.
set -u
[ $# -ge 3 ] && [ "$2" = "--" ] || { echo "usage: $0 <list> -- <cmd...>" >&2; exit 2; }
list=$(realpath "$1"); shift 2
repo=$(git rev-parse --show-toplevel) || exit 2
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
git -C "$repo" archive HEAD | tar -x -C "$work" && (cd "$work" && git init -q && git add -A && git -c user.name=c -c user.email=c@c commit -qm base) || exit 2
(cd "$work" && "$@") >"$work/.gen.log" 2>&1 || { echo "FAIL: the generator exits non-zero"; tail -5 "$work/.gen.log"; exit 1; }
bad=0
while IFS= read -r p; do [ -z "$p" ] && continue
	[ -f "$work/$p" ] || { echo "MISSING $p"; bad=1; continue; }
	git -C "$work" diff --quiet -- "$p" || { echo "DIFFERS $p"; bad=1; }
done <"$list"
other=$(git -C "$work" status --porcelain | awk '{print $2}' | grep -vxF -f "$list" | grep -v '^\.gen\.log$')
[ -n "$other" ] && { echo "WRITTEN OUTSIDE THE LIST: $other"; bad=1; }
[ $bad -eq 0 ] && echo "PASS: every generated file is reproduced" || echo FAIL; exit $bad
