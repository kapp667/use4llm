#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/ci-checks.md#git-role-split
# Claim: A18: one commit that changes use-core/src/main and use-core/src/test makes //ci:role_split exit 1
# Usage: CHECKOUT=<committed checkout> ci-git-role-split.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

run bz run --config=ci //ci:role_split -- "$(git -C "$TREE" rev-parse HEAD~1)" HEAD; expect_rc 0 "control: the clean range passes"; ok "control"
mkdir -p "$TREE/use-core/src/main/java/planted" "$TREE/use-core/src/test/java/planted"
echo "package planted; class A {}" > "$TREE/use-core/src/main/java/planted/A.java"
echo "package planted; class ATest {}" > "$TREE/use-core/src/test/java/planted/ATest.java"
git -C "$TREE" add -A && git -C "$TREE" commit -qm "planted fault" || die "could not commit"
run bz run --config=ci //ci:role_split -- HEAD~1 HEAD; expect_rc 1 "fault: one commit changes main and test"; expect_text "planted fault"
ok "refused"
echo "PASS: ci-git-role-split"
