#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/tests.md#foreign-launcher
# Claim: A6: a use-core test given the launcher of the m2_tla resolution fails with NoSuchMethodError, never in silence
# Usage: CHECKOUT=<committed checkout> tests-foreign-launcher.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u3.sh"
setup

test_ok //use-core:unit_StringUtilTest
# junit5_test derives the runner from the console launcher, so the launcher of the m2_tla resolution is given by `console`
sed -i '/name = "unit_StringUtilTest"/,/^)/ s|@m2_core//:org_junit_platform_junit_platform_console_standalone|@m2_tla//:org_junit_platform_junit_platform_console_standalone|' "$TREE/use-core/BUILD.bazel"
changed; commit_fault
test_fails //use-core:unit_StringUtilTest "NoSuchMethodError"
ok "refused loudly"
echo "PASS: tests-foreign-launcher"
