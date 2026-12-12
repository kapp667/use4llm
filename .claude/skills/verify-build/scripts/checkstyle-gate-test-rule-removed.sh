#!/usr/bin/env bash
# Journey: features/checkstyle.md#gate-test-rule-removed
# Claim: C6: with the SuppressWarnings rule removed from checkstyle.xml, gate_test fails
# Usage: CHECKOUT=<committed checkout> checkstyle-gate-test-rule-removed.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
run bzt test --config=ci //plugins/TlaPlugin:gate_test; expect_rc 0 "control: gate_test passes"
sed -i '/SuppressWarnings/d' "$TREE/plugins/TlaPlugin/checkstyle.xml"
changed; commit_fault
run bzt test --config=ci --test_output=all //plugins/TlaPlugin:gate_test; [ "$RC" -ne 0 ] || die "gate_test passed without the rule"
expect_text 'SuppressWarnings'
ok "gate_test refuses"
echo "PASS: checkstyle-gate-test-rule-removed"
