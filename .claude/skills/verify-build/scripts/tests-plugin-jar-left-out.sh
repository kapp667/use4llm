#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/tests.md#plugin-jar-left-out
# Claim: C3: the TLA+ plugin jar left out of use_home fails a TlaPlugin it target (NoSuchFileException naming TlaPlugin_plugin.jar, measured)
# Usage: CHECKOUT=<committed checkout> tests-plugin-jar-left-out.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u3.sh"
setup

test_ok //plugins/TlaPlugin:it_TlaCommandTest
sed -i 's|plugins = \["//plugins/TlaPlugin:TlaPlugin_plugin"\],|plugins = [],|' "$TREE/use-assembly/BUILD.bazel"
changed; commit_fault
test_fails //plugins/TlaPlugin:it_TlaCommandTest "NoSuchFileException.*TlaPlugin_plugin\.jar"
ok "refused"
echo "PASS: tests-plugin-jar-left-out"
