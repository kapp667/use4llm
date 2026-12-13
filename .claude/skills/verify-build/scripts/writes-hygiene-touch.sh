#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/writes-outside.md#tmp-write
# Claim: B13/F6: //ci:hygiene patched to touch /tmp/u6-fault makes the writes diff exit 1 naming /tmp/u6-fault
# Usage: CHECKOUT=<committed checkout> writes-hygiene-touch.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

RANGE="$(git -C "$TREE" rev-parse HEAD~1)..$(git -C "$TREE" rev-parse HEAD)"
writes_round() { run bash -c "cd \"$TREE\" && env PATH=\"$CUT:$WORK/bazelbin\" RUNNER_TEMP=\"$WORK\" bash ci/writes-outside.sh snap \"$WORK/before\" && env PATH=\"$CUT:$WORK/bazelbin\" \"$BZK_REAL\" --output_user_root=\"$ROOT/bazel\" run --config=ci //ci:hygiene -- $RANGE && env PATH=\"$CUT:$WORK/bazelbin\" RUNNER_TEMP=\"$WORK\" bash ci/writes-outside.sh snap \"$WORK/after\" && env RUNNER_TEMP=\"$WORK\" bash ci/writes-outside.sh diff \"$WORK/before\" \"$WORK/after\""; }
writes_round; expect_rc 0 "control: the clean hygiene check writes nothing outside"; ok "control"
plant6 hygiene_touches_tmp
RANGE="$(git -C "$TREE" rev-parse HEAD~1)..$(git -C "$TREE" rev-parse HEAD)"
writes_round; expect_rc 1 "fault: hygiene wrote /tmp/u6-fault"; expect_text "new entry outside Bazel.s output tree: /tmp/u6-fault"
ok "refused"
echo "PASS: writes-hygiene-touch"
