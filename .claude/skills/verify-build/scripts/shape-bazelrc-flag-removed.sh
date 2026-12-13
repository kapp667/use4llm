#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/outside-bazel.md#flag-removed
# Claim: B6: --experimental_use_hermetic_linux_sandbox removed from .bazelrc fails with ".bazelrc: missing <flag>"
# Usage: CHECKOUT=<committed checkout> shape-bazelrc-flag-removed.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

shape_ok
plant6 bazelrc_flag_removed
shape_fails "\.bazelrc: missing --experimental_use_hermetic_linux_sandbox"
ok "refused"
echo "PASS: shape-bazelrc-flag-removed"
