#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/outside-bazel.md#unlisted-run-line
# Claim: B5/F4: a new step 'run: python3 ci/foo.py' fails with "not in ci/outside-bazel.tsv"
# Usage: CHECKOUT=<committed checkout> shape-unlisted-run-line.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

shape_ok
plant6 run_python
shape_fails "pr\.yml: job ci: step .Planted step. runs .python3 ci/foo\.py., not in ci/outside-bazel\.tsv"
ok "refused"
echo "PASS: shape-unlisted-run-line"
