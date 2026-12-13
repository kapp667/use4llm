#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/outside-bazel.md#filter-removed
# Claim: B4/F3: the tag filter removed from full.yml fails with "selects no allowed tag filter"
# Usage: CHECKOUT=<committed checkout> shape-full-filter-removed.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

shape_ok
plant6 full_filter_removed
shape_fails "full\.yml: job full: .* selects no allowed tag filter"
ok "refused"
echo "PASS: shape-full-filter-removed"
