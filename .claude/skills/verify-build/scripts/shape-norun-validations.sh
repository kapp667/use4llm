#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/outside-bazel.md#norun-validations
# Claim: B3/F2: --norun_validations in a workflow fails workflow_shape_test with "pr.yml: --norun_validations skips the validation actions"
# Usage: CHECKOUT=<committed checkout> shape-norun-validations.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

shape_ok
plant6 norun_validations
shape_fails "pr\.yml: --norun_validations skips the validation actions"
ok "refused"
echo "PASS: shape-norun-validations"
