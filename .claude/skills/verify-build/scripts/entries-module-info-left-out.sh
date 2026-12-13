#!/usr/bin/env bash
# Journey: features/jar-entries.md#module-info-left-out
# Claim: B9: use-core.jar without module-info.class fails release_entries_test
# Usage: CHECKOUT=<committed checkout> entries-module-info-left-out.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
run bzt test --config=ci //use-assembly:release_entries_test; expect_rc 0 "control: release_entries_test passes"
sed -i '/module-info.class/d' "$TREE/use-core/BUILD.bazel"
changed; commit_fault
run bzt test --config=ci --test_output=all //use-assembly:release_entries_test; [ "$RC" -ne 0 ] || die "passed without module-info.class"
expect_text 'use-core-7.5.0.jar: missing module-info.class'
ok "refused as stated"
restore
run bzt test --config=ci //use-assembly:release_entries_test; expect_rc 0 "restored"
echo "PASS: entries-module-info-left-out"
