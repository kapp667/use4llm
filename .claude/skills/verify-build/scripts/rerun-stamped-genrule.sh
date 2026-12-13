#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/rerun-does-no-work.md#stamped-genrule
# Claim: B16/F7: a stamped genrule whose stable status changes at every build makes the second build run 1 action: noop-build.sh exits 1 with "the no-op build ran actions"
# Usage: CHECKOUT=<committed checkout> rerun-stamped-genrule.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

run bash -c "cd \"$TREE\" && env PATH=\"$CUT:$WORK/bazelbin\" bash ci/noop-build.sh --config=ci --sandbox_add_mount_pair=\"$(dirname "$CUT")\""
expect_rc 0 "control: a clean tree builds twice with no action"; ok "control"
plant6 stamped_genrule
run bash -c "cd \"$TREE\" && env PATH=\"$CUT:$WORK/bazelbin\" bash ci/noop-build.sh --config=ci --sandbox_add_mount_pair=\"$(dirname "$CUT")\""
expect_rc 1 "fault: the second build ran an action"; expect_text "the no-op build ran actions"
ok "refused"
echo "PASS: rerun-stamped-genrule"
