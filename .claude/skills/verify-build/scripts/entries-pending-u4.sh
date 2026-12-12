#!/usr/bin/env bash
# Journey: features/jar-entries.md#pending-u4
# Claim: B9: use-gui.jar and ModelValidatorPlugin.jar are printed as pending U4, never as a pass
# Usage: CHECKOUT=<committed checkout> entries-pending-u4.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
run bzt test --config=ci --test_output=all //use-assembly:release_entries_test; expect_rc 0 "release_entries_test"
for j in use-gui.jar ModelValidatorPlugin.jar; do
  expect_text "$j.*pending U4"
  reject_text "(PASS|ok|OK)[: ].*$j"
done
ok "the two fat jars are pending, not passing"
echo "PASS: entries-pending-u4"
