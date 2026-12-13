#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/ci-checks.md#links
# Claim: A12: a link to docs/missing.html fails //ci:links_test naming the file
# Usage: CHECKOUT=<committed checkout> ci-links-dead-link.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

ctest_ok //ci:links_test
plant6 dead_link
ctest_fails //ci:links_test "docs/missing\.html" "Cannot find file"
ok "refused"
echo "PASS: ci-links-dead-link"
