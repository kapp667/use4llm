#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/ci-checks.md#git-hygiene
# Claim: A17: a commit message with a session link makes //ci:hygiene exit 1 naming the commit; run outside bazel run it exits 2 with "run me with bazel run"
# Usage: CHECKOUT=<committed checkout> ci-git-session-link.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

run bz run --config=ci //ci:hygiene -- "$(git -C "$TREE" rev-parse HEAD~1)..HEAD"; expect_rc 0 "control: the clean range passes"; ok "control"
# The link is built at run time: the check refuses a tracked file that holds one.
link="https://claude.ai/code/""session_01PlantedLinkAbc"
git -C "$TREE" commit -q --allow-empty -m "planted fault

$link" || die "could not commit"
run bz run --config=ci //ci:hygiene -- "HEAD~1..HEAD"; expect_rc 1 "fault: a session link in the range"; expect_text "[0-9a-f]{7,}"; expect_text "session"
run bash -c "cd \"$TREE\" && env PATH=\"$CUT:$WORK/bazelbin\" bazel-bin/ci/hygiene HEAD~1..HEAD"; expect_rc 2 "outside bazel run"; expect_text "run me with bazel run"
ok "refused"
echo "PASS: ci-git-session-link"
