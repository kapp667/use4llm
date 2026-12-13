#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/outside-bazel.md#container-removed
# Claim: B2/F5: the container image line removed fails with "job ci runs bazel outside the pinned ubuntu:24.04 container"
# Usage: CHECKOUT=<committed checkout> shape-container-removed.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

shape_ok
plant6 container_removed
shape_fails "pr\.yml: job ci runs bazel outside the pinned ubuntu:24\.04 container"
ok "refused"
echo "PASS: shape-container-removed"
